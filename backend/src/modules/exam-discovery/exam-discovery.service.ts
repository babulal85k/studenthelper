import {
  BadRequestException,
  Injectable,
  Logger,
  NotFoundException,
  Optional,
} from '@nestjs/common';
import {
  CollectorType,
  ExtractionStatus,
  Prisma,
  ProposedAuthorityStatus,
  SourceRunStatus,
  VerificationState,
} from '@prisma/client';
import { PrismaService } from '../../prisma/prisma.service';
import { StructuredRecruitmentExtraction } from '../ai-extraction/ai-extraction.schema';
import { AuditService } from '../audit/audit.module';
import { CollectorRunnerService } from '../collectors/base/collector-runner.service';
import { assertSafeExternalHttpsUrl } from '../collectors/base/http-fetch.client';
import { TypesenseSearchService } from '../search/search.module';
import { VerificationCenterService } from '../verification/verification-center.service';

export interface ExamDiscoveryMetricsDto {
  totalDiscoveredExaminations: number;
  newlyDiscoveredExaminations: number;
  pendingVerification: number;
  verifiedExaminations: number;
  publishedExaminations: number;
  updatedExaminations: number;
  duplicateRecords: number;
  failedSourceChecks: number;
  authoritiesMonitored: number;
  lastDiscoveryTime: string | null;
  nextScheduledDiscovery: string | null;
  extractionFailures: number;
  pendingProposedAuthorities: number;
}

export interface StrictBulkEligibilityResult {
  eligible: boolean;
  reasons: string[];
}

const STRICT_REQUIRED_FIELDS = [
  'recruitmentTitle',
  'notificationNumber',
  'applicationDeadline',
  'officialApplicationUrl',
];

export function evaluateStrictBulkApprovalCriteria(input: {
  status: VerificationState;
  overallConfidence: number;
  missingFields: string[];
  sourceUrl: string;
  evidenceCount: number;
  highConfidenceEvidenceCount: number;
  documentSafetyScanPassed: boolean | null;
}): StrictBulkEligibilityResult {
  const reasons: string[] = [];

  if (
    input.status !== VerificationState.PENDING_REVIEW &&
    input.status !== VerificationState.EXTRACTED
  ) {
    reasons.push(`Status '${input.status}' is not eligible for bulk approval.`);
  }
  if (input.overallConfidence < 0.85) {
    reasons.push(`AI confidence ${input.overallConfidence} is below strict threshold 0.85.`);
  }
  const missingCritical = STRICT_REQUIRED_FIELDS.filter((f) => input.missingFields.includes(f));
  if (missingCritical.length > 0) {
    reasons.push(`Missing critical fields: ${missingCritical.join(', ')}.`);
  }
  if (input.evidenceCount < 4 || input.highConfidenceEvidenceCount < 4) {
    reasons.push(
      `Requires at least 4 high-confidence grounded evidence items (found ${input.highConfidenceEvidenceCount}/${input.evidenceCount}).`,
    );
  }
  if (!input.sourceUrl || !input.sourceUrl.startsWith('https://')) {
    reasons.push('Official HTTPS source URL is required.');
  }
  if (input.documentSafetyScanPassed === false) {
    reasons.push('Source document has not passed safety validation.');
  }

  return { eligible: reasons.length === 0, reasons };
}

@Injectable()
export class ExamDiscoveryService {
  private readonly logger = new Logger(ExamDiscoveryService.name);

  constructor(
    private readonly prisma: PrismaService,
    private readonly collectorRunner: CollectorRunnerService,
    private readonly verificationCenter: VerificationCenterService,
    private readonly auditService: AuditService,
    @Optional() private readonly searchService?: TypesenseSearchService,
  ) {}

  async getDiscoveryMetrics(): Promise<ExamDiscoveryMetricsDto> {
    const since24h = new Date(Date.now() - 24 * 60 * 60 * 1000);

    const [
      totalDiscoveredExaminations,
      newlyDiscoveredExaminations,
      pendingVerification,
      verifiedExaminations,
      publishedExaminations,
      updatedExaminations,
      duplicateAgg,
      failedSourceChecks,
      activeSources,
      latestRun,
      extractionFailures,
      pendingProposedAuthorities,
    ] = await Promise.all([
      this.prisma.extractedRecord.count(),
      this.prisma.extractedRecord.count({ where: { createdAt: { gte: since24h } } }),
      this.prisma.verificationQueueItem.count({
        where: {
          status: {
            in: [
              VerificationState.DISCOVERED,
              VerificationState.EXTRACTED,
              VerificationState.PENDING_REVIEW,
            ],
          },
        },
      }),
      this.prisma.recruitment.count({
        where: { deletedAt: null, verificationState: VerificationState.VERIFIED },
      }),
      this.prisma.recruitment.count({
        where: { deletedAt: null, verificationState: VerificationState.PUBLISHED },
      }),
      this.prisma.recruitment.count({
        where: { deletedAt: null, verificationState: VerificationState.UPDATED },
      }),
      this.prisma.sourceRun.aggregate({ _sum: { duplicateCount: true } }),
      this.prisma.sourceRun.count({
        where: {
          status: { in: [SourceRunStatus.FAILED, SourceRunStatus.BLOCKED_ACCESS_POLICY] },
          startedAt: { gte: since24h },
        },
      }),
      this.prisma.source.findMany({
        where: { isActive: true },
        select: {
          authorityId: true,
          lastCheckedAt: true,
          collectionIntervalMinutes: true,
          consecutiveFailures: true,
        },
      }),
      this.prisma.sourceRun.findFirst({
        orderBy: { startedAt: 'desc' },
        select: { startedAt: true },
      }),
      this.prisma.sourceDocument.count({
        where: { extractionStatus: ExtractionStatus.FAILED },
      }),
      this.prisma.proposedAuthority
        ? this.prisma.proposedAuthority.count({
            where: { status: ProposedAuthorityStatus.PENDING },
          })
        : Promise.resolve(0),
    ]);

    const monitoredAuthorities = new Set(activeSources.map((s) => s.authorityId)).size;

    let earliestNextMs: number | null = null;
    for (const src of activeSources) {
      const backoff =
        src.consecutiveFailures > 1 ? Math.min(16, Math.pow(2, src.consecutiveFailures - 1)) : 1;
      const intervalMs = src.collectionIntervalMinutes * 60 * 1000 * backoff;
      const nextMs = src.lastCheckedAt ? src.lastCheckedAt.getTime() + intervalMs : Date.now();
      if (earliestNextMs === null || nextMs < earliestNextMs) {
        earliestNextMs = nextMs;
      }
    }

    return {
      totalDiscoveredExaminations,
      newlyDiscoveredExaminations,
      pendingVerification,
      verifiedExaminations,
      publishedExaminations,
      updatedExaminations,
      duplicateRecords: duplicateAgg._sum.duplicateCount ?? 0,
      failedSourceChecks,
      authoritiesMonitored: monitoredAuthorities,
      lastDiscoveryTime: latestRun ? latestRun.startedAt.toISOString() : null,
      nextScheduledDiscovery: earliestNextMs ? new Date(earliestNextMs).toISOString() : null,
      extractionFailures,
      pendingProposedAuthorities,
    };
  }

  /**
   * Automatically inserts or updates a normalized Recruitment record strictly as DRAFT / PENDING_REVIEW
   * from an ExtractedRecord. Never auto-publishes; appends immutable ContentRevision and alerts admins on updates.
   */
  async autoUpsertDraftExam(extractedRecordId: string, actorId = 'system:exam-discovery') {
    const record = await this.prisma.extractedRecord.findUnique({
      where: { id: extractedRecordId },
      include: { document: true },
    });
    if (!record) {
      throw new NotFoundException(`ExtractedRecord '${extractedRecordId}' not found.`);
    }

    const authority = await this.prisma.recruitmentAuthority.findUnique({
      where: { code: record.authorityCode },
    });
    if (!authority) {
      throw new BadRequestException(`Authority '${record.authorityCode}' is not registered.`);
    }

    const payload = (record.structuredPayload ?? {}) as Partial<StructuredRecruitmentExtraction>;
    const referenceNumber =
      record.referenceNumber?.trim() ||
      payload.notificationNumber?.trim() ||
      `DISC-${record.id.slice(0, 8).toUpperCase()}`;
    const title = payload.recruitmentTitle?.trim() || record.title;
    const categorySlug = (authority.category || 'OTHER').toUpperCase();

    return this.prisma.$transaction(async (tx) => {
      const category = await tx.recruitmentCategory.upsert({
        where: { slug: categorySlug },
        update: {},
        create: { slug: categorySlug, name: categorySlug.replace(/_/g, ' ') },
      });

      const existing = await tx.recruitment.findUnique({
        where: {
          authorityId_referenceNumber: {
            authorityId: authority.id,
            referenceNumber,
          },
        },
      });

      // Never silently overwrite a PUBLISHED recruitment — record a revision & alert admin instead
      if (existing && existing.verificationState === VerificationState.PUBLISHED) {
        const nextRevision = existing.revisionNumber + 1;
        await tx.contentRevision.create({
          data: {
            entityType: 'RECRUITMENT',
            entityId: existing.id,
            revision: nextRevision,
            diffJson: {
              sourceExtractedRecordId: record.id,
              incomingTitle: title,
              incomingPayload: payload,
              note: 'Detected update to published exam; held for human verification.',
            } as unknown as Prisma.InputJsonValue,
            createdBy: actorId,
          },
        });
        await tx.adminAlert.create({
          data: {
            sourceId: record.sourceId,
            severity: 'WARNING',
            category: 'PUBLISHED_EXAM_UPDATE_DETECTED',
            message: `Update detected for published exam ${authority.code} (${referenceNumber}). Review revision #${nextRevision}.`,
            metadata: { recruitmentId: existing.id, extractedRecordId: record.id },
          },
        });
        return { action: 'REVISION_QUEUED', recruitmentId: existing.id, revision: nextRevision };
      }

      const draftState =
        record.overallConfidence >= 0.7 ? VerificationState.PENDING_REVIEW : VerificationState.DRAFT;

      const saved = existing
        ? await tx.recruitment.update({
            where: { id: existing.id },
            data: {
              title,
              shortName: payload.shortName ?? existing.shortName,
              conductingDepartment: payload.department ?? existing.conductingDepartment,
              recruitmentLevel: payload.recruitmentLevel ?? existing.recruitmentLevel,
              advertisementNumber: payload.advertisementNumber ?? existing.advertisementNumber,
              recruitmentYear: payload.recruitmentYear ?? existing.recruitmentYear,
              salarySummary: payload.salaryPayScale ?? existing.salarySummary,
              applicationMethod: payload.applicationMethod ?? existing.applicationMethod,
              nationalityReq: payload.nationalityRequirements ?? existing.nationalityReq,
              genderRestriction: payload.genderRestrictions ?? existing.genderRestriction,
              physicalStandards: payload.physicalStandards ?? existing.physicalStandards,
              technicalQualification:
                payload.technicalQualification ?? existing.technicalQualification,
              reservationDetails: payload.reservationDetails ?? existing.reservationDetails,
              verificationState: draftState,
            },
          })
        : await tx.recruitment.create({
            data: {
              referenceNumber,
              title,
              shortName: payload.shortName ?? null,
              conductingDepartment: payload.department ?? null,
              recruitmentLevel: payload.recruitmentLevel ?? null,
              advertisementNumber: payload.advertisementNumber ?? referenceNumber,
              recruitmentYear: payload.recruitmentYear ?? null,
              authorityId: authority.id,
              categoryId: category.id,
              verificationState: draftState,
              salarySummary: payload.salaryPayScale ?? null,
              applicationMethod: payload.applicationMethod ?? null,
              nationalityReq: payload.nationalityRequirements ?? null,
              genderRestriction: payload.genderRestrictions ?? null,
              physicalStandards: payload.physicalStandards ?? null,
              technicalQualification: payload.technicalQualification ?? null,
              reservationDetails: payload.reservationDetails ?? null,
              requiredDocuments: payload.requiredDocuments ?? [],
            },
          });

      await tx.extractedRecord.update({
        where: { id: record.id },
        data: { linkedEntityId: saved.id },
      });

      return {
        action: existing ? 'DRAFT_UPDATED' : 'DRAFT_CREATED',
        recruitmentId: saved.id,
        verificationState: saved.verificationState,
      };
    });
  }

  /**
   * Bulk approves ONLY queue items meeting strict verification criteria.
   * Never publishes directly — only transitions qualifying records to VERIFIED.
   */
  async bulkApproveStrict(queueItemIds: string[], adminId: string, reviewNotes?: string) {
    if (!Array.isArray(queueItemIds) || queueItemIds.length === 0) {
      throw new BadRequestException('Provide at least one queueItemId for strict bulk approval.');
    }

    const approvedIds: string[] = [];
    const skipped: Array<{ queueItemId: string; reasons: string[] }> = [];

    for (const queueItemId of queueItemIds.slice(0, 50)) {
      const item = await this.prisma.verificationQueueItem.findUnique({
        where: { id: queueItemId },
        include: {
          extractedRecord: {
            include: {
              document: { select: { safetyScanPassed: true } },
              evidence: { select: { confidenceScore: true } },
            },
          },
        },
      });

      if (!item || !item.extractedRecord) {
        skipped.push({ queueItemId, reasons: ['Queue item or extracted record not found.'] });
        continue;
      }

      const rec = item.extractedRecord;
      const highConfCount = rec.evidence.filter((e) => e.confidenceScore >= 0.75).length;
      const check = evaluateStrictBulkApprovalCriteria({
        status: item.status,
        overallConfidence: rec.overallConfidence,
        missingFields: rec.missingFields,
        sourceUrl: rec.sourceUrl,
        evidenceCount: rec.evidence.length,
        highConfidenceEvidenceCount: highConfCount,
        documentSafetyScanPassed: rec.document ? rec.document.safetyScanPassed : null,
      });

      if (!check.eligible) {
        skipped.push({ queueItemId, reasons: check.reasons });
        continue;
      }

      await this.verificationCenter.reviewQueueItem(
        queueItemId,
        {
          decision: 'APPROVE',
          reviewNotes: reviewNotes || 'Approved via strict bulk verification criteria.',
        },
        adminId,
      );
      approvedIds.push(queueItemId);
    }

    await this.auditService.record({
      adminId,
      action: 'EXAM_DISCOVERY_BULK_APPROVE',
      entityType: 'VerificationQueueItem',
      entityId: approvedIds[0] ?? 'none',
      metadata: {
        requestedCount: queueItemIds.length,
        approvedCount: approvedIds.length,
        skippedCount: skipped.length,
      },
    });

    return {
      approvedCount: approvedIds.length,
      approvedIds,
      skippedCount: skipped.length,
      skipped,
    };
  }

  /**
   * Unpublishes a live recruitment safely (transitions PUBLISHED/UPDATED -> WITHDRAWN or PENDING_REVIEW),
   * writes VerificationLog + AdminAuditLog, and purges from Typesense search index.
   */
  async unpublishRecruitment(
    recruitmentId: string,
    adminId: string,
    reason?: string,
    targetState: VerificationState = VerificationState.WITHDRAWN,
  ) {
    if (
      targetState !== VerificationState.WITHDRAWN &&
      targetState !== VerificationState.PENDING_REVIEW &&
      targetState !== VerificationState.ARCHIVED
    ) {
      throw new BadRequestException(
        'Unpublish targetState must be WITHDRAWN, PENDING_REVIEW, or ARCHIVED.',
      );
    }

    const existing = await this.prisma.recruitment.findUnique({ where: { id: recruitmentId } });
    if (!existing) {
      throw new NotFoundException(`Recruitment '${recruitmentId}' not found.`);
    }

    const updated = await this.prisma.$transaction(async (tx) => {
      const saved = await tx.recruitment.update({
        where: { id: recruitmentId },
        data: {
          verificationState: targetState,
          isCancelled: targetState === VerificationState.WITHDRAWN ? true : existing.isCancelled,
        },
      });

      await tx.verificationLog.create({
        data: {
          recruitmentId,
          actorAdminId: adminId,
          fromState: existing.verificationState,
          toState: targetState,
          comment: reason || 'Unpublished from Exam Discovery admin console.',
        },
      });

      return saved;
    });

    await this.auditService.record({
      adminId,
      action: 'RECRUITMENT_UNPUBLISHED',
      entityType: 'Recruitment',
      entityId: recruitmentId,
      metadata: { fromState: existing.verificationState, toState: targetState, reason },
    });

    if (this.searchService) {
      await this.searchService.removeRecruitment(recruitmentId).catch(() => undefined);
    }

    return updated;
  }

  listProposedAuthorities(status?: ProposedAuthorityStatus) {
    return this.prisma.proposedAuthority.findMany({
      where: status ? { status } : undefined,
      orderBy: { createdAt: 'desc' },
      take: 100,
    });
  }

  async reviewProposedAuthority(
    proposalId: string,
    decision: 'APPROVE' | 'REJECT',
    adminId: string,
    options?: {
      adapterType?: string;
      reviewNotes?: string;
      createSource?: boolean;
    },
  ) {
    const proposal = await this.prisma.proposedAuthority.findUnique({
      where: { id: proposalId },
    });
    if (!proposal) {
      throw new NotFoundException(`ProposedAuthority '${proposalId}' not found.`);
    }

    if (decision === 'REJECT') {
      const rejected = await this.prisma.proposedAuthority.update({
        where: { id: proposalId },
        data: {
          status: ProposedAuthorityStatus.REJECTED,
          reviewedByAdminId: adminId,
          reviewedAt: new Date(),
          reviewNotes: options?.reviewNotes ?? 'Rejected by admin.',
        },
      });
      await this.auditService.record({
        adminId,
        action: 'PROPOSED_AUTHORITY_REJECTED',
        entityType: 'ProposedAuthority',
        entityId: proposalId,
        metadata: { domain: proposal.domain },
      });
      return { proposal: rejected, authority: null, source: null };
    }

    assertSafeExternalHttpsUrl(proposal.officialWebsiteUrl);

    const result = await this.prisma.$transaction(async (tx) => {
      const stateExists = await tx.state.findUnique({ where: { code: proposal.stateCode } });
      const resolvedState = stateExists ? proposal.stateCode : 'IN';

      const authority = await tx.recruitmentAuthority.upsert({
        where: { code: proposal.proposedCode },
        update: {
          name: proposal.proposedName,
          officialWebsiteUrl: proposal.officialWebsiteUrl,
          isActive: true,
        },
        create: {
          code: proposal.proposedCode,
          name: proposal.proposedName,
          category: proposal.category,
          stateCode: resolvedState,
          officialWebsiteUrl: proposal.officialWebsiteUrl,
          isActive: true,
        },
      });

      const source =
        options?.createSource !== false
          ? await tx.source.create({
              data: {
                authorityId: authority.id,
                sourceName: `${authority.code} Official Portal`,
                stateCode: resolvedState,
                sourceCategory: 'RECRUITMENT',
                sourceType: 'OFFICIAL_PORTAL',
                adapterType: options?.adapterType || 'STATE_PSC_PORTAL',
                collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
                endpointUrl: proposal.officialWebsiteUrl,
                collectionIntervalMinutes: 60,
                accessPolicy: 'PUBLIC_OFFICIAL_HTTPS_NO_BYPASS',
                isActive: true,
              },
            })
          : null;

      const approved = await tx.proposedAuthority.update({
        where: { id: proposalId },
        data: {
          status: ProposedAuthorityStatus.APPROVED,
          reviewedByAdminId: adminId,
          reviewedAt: new Date(),
          reviewNotes: options?.reviewNotes ?? 'Approved and registered by admin.',
        },
      });

      return { proposal: approved, authority, source };
    });

    await this.auditService.record({
      adminId,
      action: 'PROPOSED_AUTHORITY_APPROVED',
      entityType: 'ProposedAuthority',
      entityId: proposalId,
      metadata: {
        authorityCode: result.authority.code,
        domain: proposal.domain,
        sourceCreated: Boolean(result.source),
      },
    });

    return result;
  }

  async runNationwideDiscovery(filters?: { stateCode?: string; sourceIds?: string[] }) {
    if (filters?.sourceIds && filters.sourceIds.length > 0) {
      const results = [];
      for (const sourceId of filters.sourceIds.slice(0, 50)) {
        results.push(await this.collectorRunner.runSource(sourceId));
      }
      return { evaluated: filters.sourceIds.length, executed: results.length, results };
    }

    if (filters?.stateCode) {
      const sources = await this.prisma.source.findMany({
        where: {
          isActive: true,
          stateCode: filters.stateCode.toUpperCase(),
          collectorType: { not: CollectorType.MANUAL_UPLOAD },
        },
        select: { id: true },
        take: 50,
      });
      const results = [];
      for (const s of sources) {
        results.push(await this.collectorRunner.runSource(s.id));
      }
      return { evaluated: sources.length, executed: results.length, results };
    }

    return this.collectorRunner.runDueSources();
  }
}
