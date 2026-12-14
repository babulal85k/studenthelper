import { Injectable, Logger, NotFoundException } from '@nestjs/common';
import { ChangeEventType, Prisma, VerificationState } from '@prisma/client';
import { PrismaService } from '../../prisma/prisma.service';
import { AuditService } from '../audit/audit.module';
import {
  CandidateFingerprint,
  detectStructuredChanges,
  matchCandidateAgainstExisting,
} from './change-detector.engine';

export interface DeduplicationEvaluationResult {
  extractedRecordId: string;
  classification: 'EXACT_DUPLICATE' | 'REVISION_MATCH' | 'NEW_RECORD';
  matchedEntityId: string | null;
  matchedBy: string | null;
  similarityScore: number;
  revisionNumber: number | null;
  changeEvents: Array<{
    id: string;
    changeType: ChangeEventType;
    summary: string;
    requiresReview: boolean;
  }>;
}

@Injectable()
export class DeduplicationService {
  private readonly logger = new Logger(DeduplicationService.name);

  constructor(
    private readonly prisma: PrismaService,
    private readonly auditService: AuditService,
  ) {}

  listChangeEvents(filters?: {
    changeType?: ChangeEventType;
    sourceId?: string;
    requiresReview?: boolean;
  }) {
    return this.prisma.sourceChangeEvent.findMany({
      where: {
        changeType: filters?.changeType,
        sourceId: filters?.sourceId,
        requiresReview: filters?.requiresReview,
      },
      include: {
        source: {
          select: {
            id: true,
            sourceName: true,
            authority: { select: { code: true, name: true } },
          },
        },
      },
      orderBy: { detectedAt: 'desc' },
      take: 100,
    });
  }

  getRevisionHistory(entityType: string, entityId: string) {
    return this.prisma.contentRevision.findMany({
      where: { entityType, entityId },
      orderBy: { revision: 'desc' },
      take: 50,
    });
  }

  async acknowledgeChangeEvent(eventId: string, adminId: string) {
    const existing = await this.prisma.sourceChangeEvent.findUnique({ where: { id: eventId } });
    if (!existing) {
      throw new NotFoundException(`SourceChangeEvent '${eventId}' not found.`);
    }

    const updated = await this.prisma.sourceChangeEvent.update({
      where: { id: eventId },
      data: { requiresReview: false },
    });

    await this.auditService.record({
      adminId,
      action: 'CHANGE_EVENT_ACKNOWLEDGED',
      entityType: 'SourceChangeEvent',
      entityId: eventId,
      metadata: { changeType: existing.changeType, sourceId: existing.sourceId },
    });

    return updated;
  }

  /**
   * Evaluates a newly extracted record against prior records from the same authority:
   * - Detects exact duplicates (skips without overwriting or creating noise).
   * - Detects all 10 change event types against matched revisions.
   * - Preserves original data untouched by appending immutable ContentRevision rows.
   * - Submits every detected change to the Human Verification Queue.
   */
  async evaluateExtractedRecord(
    extractedRecordId: string,
    actorId = 'system:deduplication',
  ): Promise<DeduplicationEvaluationResult> {
    const record = await this.prisma.extractedRecord.findUnique({
      where: { id: extractedRecordId },
      include: { document: true },
    });
    if (!record) {
      throw new NotFoundException(`ExtractedRecord '${extractedRecordId}' not found.`);
    }

    const incomingPayload = (record.structuredPayload ?? {}) as Record<string, unknown>;
    const incoming: CandidateFingerprint = {
      id: record.id,
      entityType: 'EXTRACTED_RECORD',
      authorityCode: record.authorityCode,
      referenceNumber: record.referenceNumber,
      recruitmentYear:
        record.recruitmentYear ??
        (typeof incomingPayload.recruitmentYear === 'number'
          ? incomingPayload.recruitmentYear
          : null),
      title: record.title,
      officialUrl: record.sourceUrl,
      pdfHash: record.document?.sha256Hash ?? null,
      contentHash: record.contentHash,
      publicationDate: record.createdAt.toISOString().slice(0, 10),
      structuredPayload: incomingPayload,
    };

    // Load prior extracted records from the same authority (excluding current record)
    const priorExtracted = await this.prisma.extractedRecord.findMany({
      where: {
        authorityCode: record.authorityCode,
        id: { not: record.id },
      },
      include: { document: { select: { sha256Hash: true } } },
      orderBy: { createdAt: 'desc' },
      take: 150,
    });

    const existingPool: CandidateFingerprint[] = priorExtracted.map((p) => {
      const payload = (p.structuredPayload ?? {}) as Record<string, unknown>;
      return {
        id: p.id,
        entityType: 'EXTRACTED_RECORD',
        authorityCode: p.authorityCode,
        referenceNumber: p.referenceNumber,
        recruitmentYear:
          p.recruitmentYear ??
          (typeof payload.recruitmentYear === 'number' ? payload.recruitmentYear : null),
        title: p.title,
        officialUrl: p.sourceUrl,
        pdfHash: p.document?.sha256Hash ?? null,
        contentHash: p.contentHash,
        publicationDate: p.createdAt.toISOString().slice(0, 10),
        structuredPayload: payload,
      };
    });

    const match = matchCandidateAgainstExisting(incoming, existingPool);

    if (match.classification === 'EXACT_DUPLICATE') {
      this.logger.log(
        `Exact duplicate detected for ExtractedRecord=${record.id} matchedBy=${match.matchedBy} existing=${match.matchedRecord?.id}`,
      );
      return {
        extractedRecordId: record.id,
        classification: 'EXACT_DUPLICATE',
        matchedEntityId: match.matchedRecord?.id ?? null,
        matchedBy: match.matchedBy,
        similarityScore: match.similarityScore,
        revisionNumber: null,
        changeEvents: [],
      };
    }

    const detectedChanges = detectStructuredChanges(incoming, match.matchedRecord);
    const targetEntityId = match.matchedRecord?.id ?? record.id;
    const targetEntityType = match.matchedRecord?.entityType ?? 'EXTRACTED_RECORD';

    const txResult = await this.prisma.$transaction(async (tx) => {
      // Determine next immutable revision number without overwriting prior revisions
      const latestRev = await tx.contentRevision.findFirst({
        where: { entityType: targetEntityType, entityId: targetEntityId },
        orderBy: { revision: 'desc' },
      });
      const nextRevision = (latestRev?.revision ?? 0) + 1;

      await tx.contentRevision.create({
        data: {
          entityType: targetEntityType,
          entityId: targetEntityId,
          revision: nextRevision,
          diffJson: {
            classification: match.classification,
            matchedBy: match.matchedBy,
            similarityScore: match.similarityScore,
            incomingRecordId: record.id,
            previousHash: match.matchedRecord?.contentHash ?? null,
            newHash: record.contentHash,
            changes: detectedChanges,
          } as unknown as Prisma.InputJsonValue,
          createdBy: actorId,
        },
      });

      const createdEvents: Array<{
        id: string;
        changeType: ChangeEventType;
        summary: string;
        requiresReview: boolean;
      }> = [];

      for (const change of detectedChanges) {
        const evt = await tx.sourceChangeEvent.create({
          data: {
            sourceId: record.sourceId,
            entityType: targetEntityType,
            entityId: targetEntityId,
            changeType: change.changeType,
            summary: change.summary,
            previousHash: match.matchedRecord?.contentHash ?? null,
            newHash: record.contentHash,
            diffJson: {
              matchedBy: match.matchedBy,
              incomingRecordId: record.id,
              diffs: change.diffs,
            } as unknown as Prisma.InputJsonValue,
            officialUrl: record.sourceUrl,
            requiresReview: true,
          },
        });

        createdEvents.push({
          id: evt.id,
          changeType: evt.changeType,
          summary: evt.summary,
          requiresReview: evt.requiresReview,
        });

        // Submit every detected change into Human Verification Queue
        await tx.verificationQueueItem.upsert({
          where: {
            entityType_entityId: {
              entityType: 'CHANGE_EVENT',
              entityId: evt.id,
            },
          },
          update: {
            extractedRecordId: record.id,
            status: VerificationState.PENDING_REVIEW,
            priority: change.priority,
          },
          create: {
            entityType: 'CHANGE_EVENT',
            entityId: evt.id,
            extractedRecordId: record.id,
            status: VerificationState.PENDING_REVIEW,
            priority: change.priority,
          },
        });

        if (
          change.changeType === ChangeEventType.RECRUITMENT_CANCELLATION ||
          change.changeType === ChangeEventType.EXAM_POSTPONEMENT
        ) {
          await tx.adminAlert.create({
            data: {
              sourceId: record.sourceId,
              severity: 'WARNING',
              category: 'HIGH_IMPACT_CHANGE',
              message: change.summary.slice(0, 350),
              metadata: {
                changeEventId: evt.id,
                changeType: change.changeType,
                extractedRecordId: record.id,
              },
            },
          });
        }
      }

      await tx.source.update({
        where: { id: record.sourceId },
        data: { lastDetectedUpdateAt: new Date() },
      });

      return { nextRevision, createdEvents };
    });

    return {
      extractedRecordId: record.id,
      classification: match.classification,
      matchedEntityId: match.matchedRecord?.id ?? null,
      matchedBy: match.matchedBy,
      similarityScore: match.similarityScore,
      revisionNumber: txResult.nextRevision,
      changeEvents: txResult.createdEvents,
    };
  }
}
