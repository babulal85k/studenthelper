import {
  BadRequestException,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { Prisma, VerificationState } from '@prisma/client';
import * as fs from 'fs';
import * as path from 'path';
import { PrismaService } from '../../prisma/prisma.service';
import { AuditService } from '../audit/audit.module';

export type ReviewDecision = 'APPROVE' | 'REJECT' | 'REQUEST_CORRECTION' | 'WITHDRAW';

export interface CorrectFieldInput {
  correctedValue: string;
  note?: string;
}

export interface ReviewDecisionInput {
  decision: ReviewDecision;
  reviewNotes?: string;
}

@Injectable()
export class VerificationCenterService {
  private readonly storageDir: string;

  constructor(
    private readonly prisma: PrismaService,
    private readonly auditService: AuditService,
  ) {
    this.storageDir =
      process.env.DOCUMENT_STORAGE_DIR ??
      path.resolve(process.cwd(), 'storage', 'official-documents');
  }

  listQueueItems(filters?: { status?: VerificationState; entityType?: string }) {
    return this.prisma.verificationQueueItem.findMany({
      where: {
        status: filters?.status,
        entityType: filters?.entityType,
      },
      include: {
        extractedRecord: {
          include: {
            document: {
              select: {
                id: true,
                fileName: true,
                originalUrl: true,
                pageCount: true,
                usedOcr: true,
                detectedLanguage: true,
              },
            },
            _count: { select: { evidence: true } },
          },
        },
      },
      orderBy: [{ priority: 'desc' }, { createdAt: 'asc' }],
      take: 100,
    });
  }

  listDiscoveredNotices(limit = 100) {
    return this.prisma.rawArticle.findMany({
      include: {
        source: {
          select: {
            id: true,
            sourceName: true,
            stateCode: true,
            authority: { select: { code: true, name: true } },
          },
        },
      },
      orderBy: { retrievedAt: 'desc' },
      take: Math.min(200, Math.max(1, limit)),
    });
  }

  /**
   * Returns a complete side-by-side Human Verification Center dossier:
   * - Queue item state, priority, reviewer metadata
   * - Original source document metadata & immutable PDF link
   * - Extracted fields, missing fields, page-level evidence quotes
   * - Prior ContentRevision history & SourceChangeEvents
   */
  async getVerificationDossier(queueItemId: string) {
    const item = await this.prisma.verificationQueueItem.findUnique({
      where: { id: queueItemId },
      include: {
        extractedRecord: {
          include: {
            document: true,
            evidence: { orderBy: [{ pageNumber: 'asc' }, { fieldName: 'asc' }] },
          },
        },
      },
    });
    if (!item) {
      throw new NotFoundException(`Verification queue item '${queueItemId}' not found.`);
    }

    const recordId = item.extractedRecordId;
    const [revisions, changeEvents] = await Promise.all([
      recordId
        ? this.prisma.contentRevision.findMany({
            where: { entityType: 'EXTRACTED_RECORD', entityId: recordId },
            orderBy: { revision: 'desc' },
            take: 30,
          })
        : Promise.resolve([]),
      recordId
        ? this.prisma.sourceChangeEvent.findMany({
            where: { entityId: recordId },
            orderBy: { detectedAt: 'desc' },
            take: 20,
          })
        : Promise.resolve([]),
    ]);

    const officialVerificationBadge =
      item.status === VerificationState.VERIFIED || item.status === VerificationState.PUBLISHED
        ? 'OFFICIALLY_VERIFIED'
        : 'UNVERIFIED_PENDING_HUMAN_REVIEW';

    return {
      queueItem: {
        id: item.id,
        entityType: item.entityType,
        entityId: item.entityId,
        priority: item.priority,
        status: item.status,
        assignedAdminId: item.assignedAdminId,
        reviewerAdminId: item.reviewerAdminId,
        reviewNotes: item.reviewNotes,
        verifiedAt: item.verifiedAt,
        createdAt: item.createdAt,
        updatedAt: item.updatedAt,
      },
      officialVerificationBadge,
      extractedRecord: item.extractedRecord,
      sourceDocument: item.extractedRecord?.document
        ? {
            id: item.extractedRecord.document.id,
            fileName: item.extractedRecord.document.fileName,
            originalUrl: item.extractedRecord.document.originalUrl,
            mimeType: item.extractedRecord.document.mimeType,
            pageCount: item.extractedRecord.document.pageCount,
            usedOcr: item.extractedRecord.document.usedOcr,
            detectedLanguage: item.extractedRecord.document.detectedLanguage,
            safetyScanPassed: item.extractedRecord.document.safetyScanPassed,
            hasLocalImmutableFile: Boolean(item.extractedRecord.document.storageUri),
            extractedTextPreview: (item.extractedRecord.document.extractedText ?? '').slice(0, 6000),
          }
        : null,
      evidence: item.extractedRecord?.evidence ?? [],
      revisions,
      changeEvents,
    };
  }

  /**
   * Corrects an inaccurate extracted field value without ever overwriting the original extracted value.
   * Updates ExtractionEvidence.correctedValue, merges into structuredPayload, appends an immutable ContentRevision,
   * and writes an AdminAuditLog entry.
   */
  async correctEvidenceField(
    evidenceId: string,
    input: CorrectFieldInput,
    adminId: string,
  ) {
    const cleanValue = input.correctedValue?.trim();
    if (!cleanValue) {
      throw new BadRequestException('Corrected value must be non-empty.');
    }

    const ev = await this.prisma.extractionEvidence.findUnique({
      where: { id: evidenceId },
      include: { extractedRecord: true },
    });
    if (!ev) {
      throw new NotFoundException(`ExtractionEvidence '${evidenceId}' not found.`);
    }

    const updated = await this.prisma.$transaction(async (tx) => {
      // Preserve originalValue untouched; store reviewer correction in correctedValue
      const savedEv = await tx.extractionEvidence.update({
        where: { id: ev.id },
        data: {
          correctedValue: cleanValue,
          verificationState: VerificationState.VERIFIED,
        },
      });

      const currentPayload = {
        ...((ev.extractedRecord.structuredPayload ?? {}) as Record<string, unknown>),
      };
      currentPayload[ev.fieldName] = coerceCorrectionValue(ev.fieldName, cleanValue);

      const remainingMissing = (ev.extractedRecord.missingFields ?? []).filter(
        (f) => f !== ev.fieldName,
      );

      await tx.extractedRecord.update({
        where: { id: ev.extractedRecordId },
        data: {
          structuredPayload: currentPayload as Prisma.InputJsonValue,
          missingFields: remainingMissing,
        },
      });

      const latestRev = await tx.contentRevision.findFirst({
        where: { entityType: 'EXTRACTED_RECORD', entityId: ev.extractedRecordId },
        orderBy: { revision: 'desc' },
      });

      await tx.contentRevision.create({
        data: {
          entityType: 'EXTRACTED_RECORD',
          entityId: ev.extractedRecordId,
          revision: (latestRev?.revision ?? 0) + 1,
          diffJson: {
            action: 'FIELD_CORRECTION',
            fieldName: ev.fieldName,
            originalValue: ev.originalValue,
            correctedValue: cleanValue,
            note: input.note ?? null,
          } as Prisma.InputJsonValue,
          createdBy: adminId,
        },
      });

      return savedEv;
    });

    await this.auditService.record({
      adminId,
      action: 'EVIDENCE_FIELD_CORRECTED',
      entityType: 'ExtractionEvidence',
      entityId: ev.id,
      metadata: {
        extractedRecordId: ev.extractedRecordId,
        fieldName: ev.fieldName,
        originalValue: ev.originalValue,
        correctedValue: cleanValue,
      },
    });

    return updated;
  }

  /**
   * Executes a human reviewer decision on a VerificationQueueItem.
   * ONLY APPROVE grants VERIFIED / OFFICIALLY_VERIFIED status, always recording reviewerAdminId, verifiedAt,
   * immutable ContentRevision, and AdminAuditLog.
   */
  async reviewQueueItem(
    queueItemId: string,
    input: ReviewDecisionInput,
    adminId: string,
  ) {
    const item = await this.prisma.verificationQueueItem.findUnique({
      where: { id: queueItemId },
      include: { extractedRecord: true },
    });
    if (!item) {
      throw new NotFoundException(`Verification queue item '${queueItemId}' not found.`);
    }

    const now = new Date();
    let nextState: VerificationState;
    let auditAction: string;

    switch (input.decision) {
      case 'APPROVE':
        nextState = VerificationState.VERIFIED;
        auditAction = 'VERIFICATION_APPROVED_OFFICIALLY_VERIFIED';
        break;
      case 'REJECT':
        nextState = VerificationState.REJECTED;
        auditAction = 'VERIFICATION_REJECTED';
        break;
      case 'REQUEST_CORRECTION':
        if (!input.reviewNotes?.trim()) {
          throw new BadRequestException(
            'reviewNotes is required when requesting corrections.',
          );
        }
        nextState = VerificationState.PENDING_REVIEW;
        auditAction = 'VERIFICATION_CORRECTION_REQUESTED';
        break;
      case 'WITHDRAW':
        nextState = VerificationState.WITHDRAWN;
        auditAction = 'VERIFICATION_WITHDRAWN';
        break;
      default:
        throw new BadRequestException(`Unsupported verification decision: ${String(input.decision)}`);
    }

    const saved = await this.prisma.$transaction(async (tx) => {
      const updatedQueue = await tx.verificationQueueItem.update({
        where: { id: item.id },
        data: {
          status: nextState,
          reviewerAdminId: adminId,
          reviewNotes: input.reviewNotes?.trim() || item.reviewNotes,
          verifiedAt:
            input.decision === 'APPROVE' || input.decision === 'REJECT'
              ? now
              : item.verifiedAt,
        },
      });

      if (item.extractedRecordId) {
        await tx.extractedRecord.update({
          where: { id: item.extractedRecordId },
          data: { verificationState: nextState },
        });

        if (input.decision === 'APPROVE') {
          await tx.extractionEvidence.updateMany({
            where: { extractedRecordId: item.extractedRecordId },
            data: { verificationState: VerificationState.VERIFIED },
          });
        } else if (input.decision === 'REJECT') {
          await tx.extractionEvidence.updateMany({
            where: { extractedRecordId: item.extractedRecordId },
            data: { verificationState: VerificationState.REJECTED },
          });
        }

        const latestRev = await tx.contentRevision.findFirst({
          where: { entityType: 'EXTRACTED_RECORD', entityId: item.extractedRecordId },
          orderBy: { revision: 'desc' },
        });

        await tx.contentRevision.create({
          data: {
            entityType: 'EXTRACTED_RECORD',
            entityId: item.extractedRecordId,
            revision: (latestRev?.revision ?? 0) + 1,
            diffJson: {
              action: auditAction,
              decision: input.decision,
              fromState: item.status,
              toState: nextState,
              officialVerificationBadge:
                input.decision === 'APPROVE' ? 'OFFICIALLY_VERIFIED' : 'NOT_VERIFIED',
              reviewNotes: input.reviewNotes?.trim() ?? null,
            } as Prisma.InputJsonValue,
            createdBy: adminId,
          },
        });
      }

      if (item.entityType === 'CHANGE_EVENT') {
        await tx.sourceChangeEvent.updateMany({
          where: { id: item.entityId },
          data: { requiresReview: input.decision === 'REQUEST_CORRECTION' },
        });
      }

      return updatedQueue;
    });

    await this.auditService.record({
      adminId,
      action: auditAction,
      entityType: 'VerificationQueueItem',
      entityId: item.id,
      metadata: {
        decision: input.decision,
        extractedRecordId: item.extractedRecordId,
        previousState: item.status,
        newState: nextState,
        reviewNotes: input.reviewNotes?.trim() ?? null,
      },
    });

    return {
      ...saved,
      officialVerificationBadge:
        nextState === VerificationState.VERIFIED ? 'OFFICIALLY_VERIFIED' : 'UNVERIFIED',
    };
  }

  /**
   * Safely resolves the immutable official document path under DOCUMENT_STORAGE_DIR for Admin PDF preview.
   */
  async getImmutableDocumentFile(documentId: string): Promise<{
    filePath: string;
    fileName: string;
    mimeType: string;
  }> {
    const doc = await this.prisma.sourceDocument.findUnique({ where: { id: documentId } });
    if (!doc || !doc.storageUri) {
      throw new NotFoundException(`Stored official document '${documentId}' not found.`);
    }

    const resolvedBase = path.resolve(this.storageDir);
    const resolvedTarget = path.resolve(doc.storageUri);
    if (!resolvedTarget.startsWith(resolvedBase) || !fs.existsSync(resolvedTarget)) {
      throw new NotFoundException('Immutable official document file is unavailable on storage.');
    }

    return {
      filePath: resolvedTarget,
      fileName: doc.fileName,
      mimeType: doc.mimeType,
    };
  }
}

function coerceCorrectionValue(fieldName: string, raw: string): unknown {
  if (
    fieldName === 'totalVacancies' ||
    fieldName === 'minAgeYears' ||
    fieldName === 'maxAgeYears'
  ) {
    const num = Number(raw.replace(/,/g, ''));
    return Number.isFinite(num) ? Math.floor(num) : raw;
  }
  return raw;
}
