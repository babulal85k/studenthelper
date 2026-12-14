import { BadRequestException, Injectable, Logger, NotFoundException } from '@nestjs/common';
import {
  CollectorType,
  SourceHealthStatus,
  SourceRunStatus,
  VerificationState,
} from '@prisma/client';
import { PrismaService } from '../../../prisma/prisma.service';
import {
  AccessPolicyBlockedError,
  CollectedNoticeCandidate,
  computeSha256,
} from './collector.interface';
import { CollectorRegistryService } from './collector-registry.service';
import { CompliantHttpFetcher } from './http-fetch.client';
import { detectUnknownOfficialAuthorities } from './unknown-authority.detector';

const STALE_LOCK_MS = 10 * 60 * 1000; // 10 minutes

export interface RunSourceResult {
  sourceId: string;
  runId: string;
  status: SourceRunStatus;
  notModified: boolean;
  itemsFetched: number;
  newItemsCount: number;
  duplicateCount: number;
  documentsDiscovered: number;
  durationMs: number;
  errorMessage?: string;
}

@Injectable()
export class CollectorRunnerService {
  private readonly logger = new Logger(CollectorRunnerService.name);

  constructor(
    private readonly prisma: PrismaService,
    private readonly registry: CollectorRegistryService,
    private readonly fetcher: CompliantHttpFetcher,
  ) {}

  async runSource(sourceId: string): Promise<RunSourceResult> {
    const startedAt = new Date();
    const source = await this.prisma.source.findUnique({
      where: { id: sourceId },
      include: { authority: true },
    });
    if (!source) {
      throw new NotFoundException(`Source '${sourceId}' not found.`);
    }
    if (!source.isActive) {
      throw new BadRequestException(`Source '${source.sourceName || source.id}' is disabled.`);
    }

    const adapter = this.registry.resolve(source.adapterType, source.collectorType);
    if (!adapter) {
      throw new BadRequestException(
        `Source '${source.sourceName || source.id}' uses collectorType '${source.collectorType}' which does not run automated polling.`,
      );
    }

    // Atomic per-source lock prevents simultaneous duplicate collection jobs
    const staleThreshold = new Date(startedAt.getTime() - STALE_LOCK_MS);
    const lockAttempt = await this.prisma.source.updateMany({
      where: {
        id: source.id,
        OR: [{ isLocked: false }, { lockedAt: { lt: staleThreshold } }],
      },
      data: { isLocked: true, lockedAt: startedAt },
    });

    if (lockAttempt.count === 0) {
      const skippedRun = await this.prisma.sourceRun.create({
        data: {
          sourceId: source.id,
          status: SourceRunStatus.SKIPPED_LOCKED,
          startedAt,
          finishedAt: new Date(),
          durationMs: 0,
          errorMessage: 'Another collector job is already running for this source.',
        },
      });
      return {
        sourceId: source.id,
        runId: skippedRun.id,
        status: SourceRunStatus.SKIPPED_LOCKED,
        notModified: false,
        itemsFetched: 0,
        newItemsCount: 0,
        duplicateCount: 0,
        documentsDiscovered: 0,
        durationMs: 0,
      };
    }

    const run = await this.prisma.sourceRun.create({
      data: {
        sourceId: source.id,
        status: SourceRunStatus.RUNNING,
        startedAt,
      },
    });

    try {
      const fetchResult = await adapter.collect({
        sourceId: source.id,
        authorityCode: source.authority.code,
        authorityName: source.authority.name,
        stateCode: source.stateCode || source.authority.stateCode,
        sourceCategory: source.sourceCategory,
        endpointUrl: source.endpointUrl,
        accessPolicy: source.accessPolicy,
        etag: source.etag,
        lastModifiedHeader: source.lastModifiedHeader,
        configJson: (source.configJson as Record<string, unknown> | null) ?? null,
        fetcher: this.fetcher,
      });

      const finishedAt = new Date();
      const durationMs = finishedAt.getTime() - startedAt.getTime();

      if (fetchResult.notModified) {
        await this.prisma.sourceRun.update({
          where: { id: run.id },
          data: {
            status: SourceRunStatus.SUCCESS,
            finishedAt,
            durationMs,
            httpStatusCode: fetchResult.httpStatusCode,
          },
        });
        await this.prisma.source.update({
          where: { id: source.id },
          data: {
            lastRunAt: finishedAt,
            lastCheckedAt: finishedAt,
            lastSuccessfulAt: finishedAt,
            consecutiveFailures: 0,
            errorStatus: null,
            healthStatus: SourceHealthStatus.HEALTHY,
            lastStatus: 'SUCCESS (304 Not Modified)',
            ...(fetchResult.etag ? { etag: fetchResult.etag } : {}),
            ...(fetchResult.lastModified ? { lastModifiedHeader: fetchResult.lastModified } : {}),
          },
        });
        return {
          sourceId: source.id,
          runId: run.id,
          status: SourceRunStatus.SUCCESS,
          notModified: true,
          itemsFetched: 0,
          newItemsCount: 0,
          duplicateCount: 0,
          documentsDiscovered: 0,
          durationMs,
        };
      }

      const persisted = await this.persistDiscoveredCandidates(
        source,
        run.id,
        fetchResult.candidates,
      );

      await this.prisma.sourceRun.update({
        where: { id: run.id },
        data: {
          status: SourceRunStatus.SUCCESS,
          finishedAt,
          durationMs,
          httpStatusCode: fetchResult.httpStatusCode,
          itemsFetched: fetchResult.candidates.length,
          newItemsCount: persisted.newItemsCount,
          duplicateCount: persisted.duplicateCount,
          documentsFound: persisted.documentsDiscovered,
          contentHash: fetchResult.pageContentHash,
        },
      });

      await this.prisma.source.update({
        where: { id: source.id },
        data: {
          lastRunAt: finishedAt,
          lastCheckedAt: finishedAt,
          lastSuccessfulAt: finishedAt,
          ...(persisted.newItemsCount > 0 ? { lastDetectedUpdateAt: finishedAt } : {}),
          consecutiveFailures: 0,
          errorStatus: null,
          healthStatus: SourceHealthStatus.HEALTHY,
          lastStatus: `SUCCESS (${persisted.newItemsCount} new, ${persisted.duplicateCount} dup)`,
          etag: fetchResult.etag ?? source.etag,
          lastModifiedHeader: fetchResult.lastModified ?? source.lastModifiedHeader,
        },
      });

      return {
        sourceId: source.id,
        runId: run.id,
        status: SourceRunStatus.SUCCESS,
        notModified: false,
        itemsFetched: fetchResult.candidates.length,
        newItemsCount: persisted.newItemsCount,
        duplicateCount: persisted.duplicateCount,
        documentsDiscovered: persisted.documentsDiscovered,
        durationMs,
      };
    } catch (err) {
      const finishedAt = new Date();
      const durationMs = finishedAt.getTime() - startedAt.getTime();
      const isBlocked = err instanceof AccessPolicyBlockedError;
      const message = err instanceof Error ? err.message : 'Collector run failed';
      const runStatus = isBlocked ? SourceRunStatus.BLOCKED_ACCESS_POLICY : SourceRunStatus.FAILED;
      const nextFailures = (source.consecutiveFailures ?? 0) + 1;
      const nextHealth = isBlocked
        ? SourceHealthStatus.BLOCKED
        : nextFailures >= 3
          ? SourceHealthStatus.FAILING
          : SourceHealthStatus.DEGRADED;

      this.logger.warn(`Collector run failed for source=${source.id} (${runStatus}): ${message}`);

      await this.prisma.sourceRun.update({
        where: { id: run.id },
        data: {
          status: runStatus,
          finishedAt,
          durationMs,
          httpStatusCode: isBlocked ? err.httpStatusCode ?? null : null,
          errorMessage: message.slice(0, 500),
        },
      });

      await this.prisma.source.update({
        where: { id: source.id },
        data: {
          lastRunAt: finishedAt,
          lastCheckedAt: finishedAt,
          consecutiveFailures: nextFailures,
          errorStatus: message.slice(0, 240),
          healthStatus: nextHealth,
          lastStatus: `${runStatus}: ${message.slice(0, 160)}`,
        },
      });

      if (isBlocked || nextFailures >= 3) {
        await this.prisma.adminAlert.create({
          data: {
            sourceId: source.id,
            severity: isBlocked ? 'HIGH' : 'CRITICAL',
            category: isBlocked ? 'ACCESS_POLICY_BLOCKED' : 'COLLECTOR_FAILING',
            message: `${source.authority.code} (${source.sourceName || source.id}): ${message.slice(0, 220)}`,
            metadata: {
              consecutiveFailures: nextFailures,
              runId: run.id,
            },
          },
        });
      }

      return {
        sourceId: source.id,
        runId: run.id,
        status: runStatus,
        notModified: false,
        itemsFetched: 0,
        newItemsCount: 0,
        duplicateCount: 0,
        documentsDiscovered: 0,
        durationMs,
        errorMessage: message,
      };
    } finally {
      await this.prisma.source.update({
        where: { id: source.id },
        data: { isLocked: false, lockedAt: null },
      });
    }
  }

  /**
   * Executes all enabled automated sources whose collection interval has elapsed.
   * Designed for Cloud Scheduler / Cloud Tasks periodic invocation.
   */
  async runDueSources(): Promise<{ evaluated: number; executed: number; results: RunSourceResult[] }> {
    const now = Date.now();
    const sources = await this.prisma.source.findMany({
      where: {
        isActive: true,
        collectorType: { not: CollectorType.MANUAL_UPLOAD },
      },
      orderBy: { lastCheckedAt: 'asc' },
    });

    const due = sources.filter((src) => {
      if (!src.lastCheckedAt) return true;
      const elapsedMs = now - src.lastCheckedAt.getTime();
      const failures = src.consecutiveFailures ?? 0;
      const backoffMultiplier = failures > 1 ? Math.min(16, Math.pow(2, failures - 1)) : 1;
      const requiredMs = src.collectionIntervalMinutes * 60 * 1000 * backoffMultiplier;
      return elapsedMs >= requiredMs;
    });

    const results: RunSourceResult[] = [];
    for (const src of due) {
      results.push(await this.runSource(src.id));
    }

    return {
      evaluated: sources.length,
      executed: results.length,
      results,
    };
  }

  private async persistDiscoveredCandidates(
    source: {
      id: string;
      authorityId: string;
      sourceCategory: string;
      stateCode: string;
      authority: { code: string; name: string; category: string; stateCode: string };
    },
    runId: string,
    candidates: CollectedNoticeCandidate[],
  ): Promise<{ newItemsCount: number; duplicateCount: number; documentsDiscovered: number }> {
    let newItemsCount = 0;
    let duplicateCount = 0;
    let documentsDiscovered = 0;

    if (source.sourceCategory.toUpperCase() === 'NEWS') {
      for (const candidate of candidates) {
        const existingArticle = await this.prisma.rawArticle.findUnique({
          where: { contentHash: candidate.contentHash },
        });
        if (existingArticle) {
          duplicateCount++;
          continue;
        }
        const createdArticle = await this.prisma.rawArticle.create({
          data: {
            sourceId: source.id,
            externalId: candidate.referenceNumber,
            headline: candidate.title,
            shortSummary: candidate.rawSummary?.slice(0, 480) ?? null,
            publisher: source.authority.name,
            originalUrl: candidate.noticeUrl,
            contentHash: candidate.contentHash,
            stateCode: candidate.stateCodes[0] ?? source.stateCode,
            categorySlug: candidate.noticeType === 'NEWS' ? 'CURRENT_AFFAIRS' : candidate.noticeType,
            publishedAt: candidate.publishedAt ?? null,
            verificationState: VerificationState.DISCOVERED,
          },
        });
        await this.prisma.verificationQueueItem.upsert({
          where: {
            entityType_entityId: { entityType: 'RAW_ARTICLE', entityId: createdArticle.id },
          },
          update: {},
          create: {
            entityType: 'RAW_ARTICLE',
            entityId: createdArticle.id,
            status: VerificationState.DISCOVERED,
            priority: 40,
          },
        });
        newItemsCount++;
      }
      return { newItemsCount, duplicateCount, documentsDiscovered };
    }

    const fallbackCategory =
      (await this.prisma.recruitmentCategory.findFirst({
        where: { slug: source.authority.category },
      })) ?? (await this.prisma.recruitmentCategory.findFirst({ where: { slug: 'OTHER' } }));

    if (!fallbackCategory) {
      throw new BadRequestException('Recruitment categories must be seeded before collection.');
    }

    for (const candidate of candidates) {
      const existing = await this.prisma.recruitment.findUnique({
        where: {
          authorityId_referenceNumber: {
            authorityId: source.authorityId,
            referenceNumber: candidate.referenceNumber,
          },
        },
      });

      if (existing) {
        duplicateCount++;
        continue;
      }

      // Strictly enters as DISCOVERED — NEVER VERIFIED or PUBLISHED directly
      const created = await this.prisma.recruitment.create({
        data: {
          authorityId: source.authorityId,
          categoryId: fallbackCategory.id,
          referenceNumber: candidate.referenceNumber,
          title: candidate.title,
          verificationState: VerificationState.DISCOVERED,
          states: {
            create: candidate.stateCodes.map((code) => ({ stateCode: code.toUpperCase() })),
          },
          officialLinks: {
            create: {
              linkType: candidate.noticeType === 'RECRUITMENT' ? 'NOTIFICATION' : candidate.noticeType,
              label: `Official ${candidate.noticeType.replace(/_/g, ' ')}`,
              url: candidate.noticeUrl,
            },
          },
          officialNotices: {
            create: {
              title: candidate.title,
              noticeUrl: candidate.noticeUrl,
              sha256Hash: candidate.contentHash,
              retrievedAt: new Date(),
            },
          },
        },
      });

      await this.prisma.verificationQueueItem.upsert({
        where: {
          entityType_entityId: { entityType: 'RECRUITMENT', entityId: created.id },
        },
        update: {},
        create: {
          entityType: 'RECRUITMENT',
          entityId: created.id,
          status: VerificationState.DISCOVERED,
          priority: candidate.noticeType === 'RESULT' || candidate.noticeType === 'ADMIT_CARD' ? 80 : 60,
        },
      });

      for (const doc of candidate.documents) {
        const docUrlHash = computeSha256(doc.url);
        const existingDoc = await this.prisma.sourceDocument.findUnique({
          where: { sha256Hash: docUrlHash },
        });
        if (!existingDoc) {
          await this.prisma.sourceDocument.create({
            data: {
              sourceId: source.id,
              sourceRunId: runId,
              originalUrl: doc.url,
              fileName: doc.fileName,
              mimeType: doc.mimeType,
              sha256Hash: docUrlHash,
            },
          });
          documentsDiscovered++;
        }
      }

      newItemsCount++;
    }

    await this.recordUnknownAuthorityProposals(source.id, source.stateCode, candidates);

    return { newItemsCount, duplicateCount, documentsDiscovered };
  }

  private async recordUnknownAuthorityProposals(
    sourceId: string,
    defaultStateCode: string,
    candidates: CollectedNoticeCandidate[],
  ): Promise<void> {
    if (candidates.length === 0) return;
    if (!this.prisma.proposedAuthority || !this.prisma.recruitmentAuthority?.findMany) {
      return;
    }

    try {
      const existingAuthorities = await this.prisma.recruitmentAuthority.findMany({
        select: { officialWebsiteUrl: true },
      });
      const registeredDomains = new Set<string>();
      for (const auth of existingAuthorities) {
        try {
          registeredDomains.add(new URL(auth.officialWebsiteUrl).hostname.toLowerCase());
        } catch {
          // ignore malformed historical URL
        }
      }

      const proposals = detectUnknownOfficialAuthorities(
        candidates,
        registeredDomains,
        defaultStateCode,
      );
      for (const proposal of proposals) {
        await this.prisma.proposedAuthority.upsert({
          where: { domain: proposal.domain },
          update: {
            sampleNoticeTitle: proposal.sampleNoticeTitle,
            discoveredFromUrl: proposal.discoveredFromUrl,
          },
          create: {
            proposedCode: proposal.proposedCode,
            proposedName: proposal.proposedName,
            domain: proposal.domain,
            officialWebsiteUrl: proposal.officialWebsiteUrl,
            stateCode: proposal.stateCode,
            category: proposal.category,
            discoveredFromSourceId: sourceId,
            discoveredFromUrl: proposal.discoveredFromUrl,
            sampleNoticeTitle: proposal.sampleNoticeTitle,
          },
        });
      }
    } catch (err) {
      this.logger.warn(
        `Unknown authority proposal check skipped: ${err instanceof Error ? err.message : 'error'}`,
      );
    }
  }
}
