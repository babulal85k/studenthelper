import {
  BadRequestException,
  Injectable,
  Logger,
  NotFoundException,
  Optional,
} from '@nestjs/common';
import { Prisma, VerificationState } from '@prisma/client';
import { PrismaService } from '../../prisma/prisma.service';
import { StructuredRecruitmentExtraction } from '../ai-extraction/ai-extraction.schema';
import { AuditService } from '../audit/audit.module';
import { FirestoreSyncService } from '../firestore-sync/firestore-sync.module';
import { NotificationDispatcherService } from '../notifications/notification-dispatcher.service';
import { TypesenseSearchService } from '../search/search.module';

export interface PublishExtractedRecruitmentOptions {
  categorySlug?: string;
  revisionSummary?: string;
  comment?: string;
}

export interface PublishRawNewsOptions {
  categorySlug?: string;
  headline?: string;
  shortSummary?: string;
  stateCode?: string;
}

const DEFAULT_NEWS_CATEGORY_NAMES: Record<string, string> = {
  'government-jobs': 'Government Jobs',
  'recruitment-news': 'Recruitment News',
  'education-news': 'Education News',
  'examination-updates': 'Examination Updates',
  'government-schemes': 'Government Schemes',
  'current-affairs': 'Current Affairs',
  'state-news': 'State News',
  'important-announcements': 'Important Announcements',
};

@Injectable()
export class PublishingService {
  private readonly logger = new Logger(PublishingService.name);

  constructor(
    private readonly prisma: PrismaService,
    private readonly auditService: AuditService,
    private readonly searchService: TypesenseSearchService,
    @Optional() private readonly notificationDispatcher?: NotificationDispatcherService,
    @Optional() private readonly firestoreSync?: FirestoreSyncService,
  ) {}

  /**
   * Atomically promotes a human-VERIFIED ExtractedRecord into the normalized Recruitment tables,
   * preserving immutable revision/audit history and indexing into Typesense.
   * NEVER allows publishing records that have not passed human verification (VERIFIED).
   */
  async publishVerifiedExtractedRecord(
    extractedRecordId: string,
    adminId: string,
    options: PublishExtractedRecruitmentOptions = {},
  ) {
    const record = await this.prisma.extractedRecord.findUnique({
      where: { id: extractedRecordId },
      include: {
        document: true,
        evidence: true,
      },
    });
    if (!record) {
      throw new NotFoundException(`ExtractedRecord '${extractedRecordId}' not found.`);
    }

    // Strict verification gate: only human-approved VERIFIED records may be published
    if (record.verificationState !== VerificationState.VERIFIED) {
      throw new BadRequestException(
        `Cannot publish ExtractedRecord '${extractedRecordId}' in state '${record.verificationState}'. Human approval (VERIFIED) is required first.`,
      );
    }

    const authority = await this.prisma.recruitmentAuthority.findUnique({
      where: { code: record.authorityCode },
    });
    if (!authority) {
      throw new BadRequestException(
        `Registered authority '${record.authorityCode}' not found in recruitment_authorities.`,
      );
    }

    const payload = (record.structuredPayload ?? {}) as Partial<StructuredRecruitmentExtraction>;
    const referenceNumber =
      record.referenceNumber?.trim() ||
      payload.notificationNumber?.trim() ||
      `VERIFIED-${record.id.slice(0, 8).toUpperCase()}`;
    const title = payload.recruitmentTitle?.trim() || record.title;
    const categorySlug = (options.categorySlug?.trim() || 'central-govt').toLowerCase();

    const now = new Date();
    const result = await this.prisma.$transaction(async (tx) => {
      // Ensure RecruitmentCategory exists
      const category = await tx.recruitmentCategory.upsert({
        where: { slug: categorySlug },
        update: {},
        create: {
          slug: categorySlug,
          name: formatSlugTitle(categorySlug),
        },
      });

      // Check if Recruitment with same (authorityId, referenceNumber) already exists (revision update)
      const existing = await tx.recruitment.findUnique({
        where: {
          authorityId_referenceNumber: {
            authorityId: authority.id,
            referenceNumber,
          },
        },
      });

      const nextRevision = existing ? existing.revisionNumber + 1 : 1;

      const recruitment = existing
        ? await tx.recruitment.update({
            where: { id: existing.id },
            data: {
              title,
              categoryId: category.id,
              verificationState: VerificationState.PUBLISHED,
              lastVerifiedAt: now,
              publishedAt: now,
              revisionNumber: nextRevision,
              salarySummary: payload.salaryPayScale ?? existing.salarySummary,
            },
          })
        : await tx.recruitment.create({
            data: {
              referenceNumber,
              title,
              authorityId: authority.id,
              categoryId: category.id,
              verificationState: VerificationState.PUBLISHED,
              lastVerifiedAt: now,
              publishedAt: now,
              revisionNumber: 1,
              salarySummary: payload.salaryPayScale ?? null,
            },
          });

      // Sync state coverage (only valid existing state codes in states table)
      const candidateStates = record.stateCodes.length > 0 ? record.stateCodes : ['IN'];
      const validStates = await tx.state.findMany({
        where: { code: { in: candidateStates } },
        select: { code: true },
      });
      if (validStates.length > 0) {
        await tx.recruitmentState.deleteMany({ where: { recruitmentId: recruitment.id } });
        await tx.recruitmentState.createMany({
          data: validStates.map((s) => ({
            recruitmentId: recruitment.id,
            stateCode: s.code,
          })),
          skipDuplicates: true,
        });
      }

      // Sync dates (OPENING / CLOSING)
      const datesToCreate: Array<{ recruitmentId: string; dateType: string; eventDate: Date }> = [];
      if (payload.applicationStartDate && isValidIsoDate(payload.applicationStartDate)) {
        datesToCreate.push({
          recruitmentId: recruitment.id,
          dateType: 'OPENING',
          eventDate: new Date(`${payload.applicationStartDate}T00:00:00Z`),
        });
      }
      if (payload.applicationDeadline && isValidIsoDate(payload.applicationDeadline)) {
        datesToCreate.push({
          recruitmentId: recruitment.id,
          dateType: 'CLOSING',
          eventDate: new Date(`${payload.applicationDeadline}T23:59:59Z`),
        });
      }
      if (datesToCreate.length > 0) {
        await tx.recruitmentDate.deleteMany({ where: { recruitmentId: recruitment.id } });
        await tx.recruitmentDate.createMany({ data: datesToCreate });
      }

      // Sync vacancy totals
      if (typeof payload.totalVacancies === 'number' && payload.totalVacancies > 0) {
        await tx.vacancyTotal.deleteMany({ where: { recruitmentId: recruitment.id } });
        await tx.vacancyTotal.create({
          data: {
            recruitmentId: recruitment.id,
            postName: title.slice(0, 140),
            totalCount: payload.totalVacancies,
            breakdownJson:
              payload.categoryWiseVacancies && payload.categoryWiseVacancies.length > 0
                ? (payload.categoryWiseVacancies as unknown as Prisma.InputJsonValue)
                : Prisma.JsonNull,
          },
        });
      }

      // Sync age rules
      if (
        typeof payload.minAgeYears === 'number' &&
        typeof payload.maxAgeYears === 'number'
      ) {
        const cutoff =
          payload.ageCutoffDate && isValidIsoDate(payload.ageCutoffDate)
            ? new Date(`${payload.ageCutoffDate}T00:00:00Z`)
            : now;
        await tx.ageRule.deleteMany({ where: { recruitmentId: recruitment.id } });
        await tx.ageRule.create({
          data: {
            recruitmentId: recruitment.id,
            minAgeYears: payload.minAgeYears,
            maxAgeYears: payload.maxAgeYears,
            cutoffDate: cutoff,
          },
        });
      }

      // Sync category relaxations
      if (Array.isArray(payload.categoryRelaxations) && payload.categoryRelaxations.length > 0) {
        await tx.ageRelaxation.deleteMany({ where: { recruitmentId: recruitment.id } });
        await tx.ageRelaxation.createMany({
          data: payload.categoryRelaxations.map((r) => ({
            recruitmentId: recruitment.id,
            categoryCode: r.categoryCode,
            relaxationYears: r.relaxationYears,
          })),
        });
      }

      // Sync educational qualification rule
      if (payload.educationalQualification) {
        await tx.qualificationRule.deleteMany({ where: { recruitmentId: recruitment.id } });
        await tx.qualificationRule.create({
          data: {
            recruitmentId: recruitment.id,
            requiredLevel: payload.educationalQualification.slice(0, 180),
            requiredStream: payload.requiredSubjects?.slice(0, 180) ?? null,
          },
        });
      }

      // Sync application fees
      if (Array.isArray(payload.applicationFees) && payload.applicationFees.length > 0) {
        await tx.applicationFee.deleteMany({ where: { recruitmentId: recruitment.id } });
        await tx.applicationFee.createMany({
          data: payload.applicationFees.map((f) => ({
            recruitmentId: recruitment.id,
            categoryLabel: f.categoryLabel,
            amountInr: f.amountInr,
          })),
        });
      }

      // Sync selection stages
      if (Array.isArray(payload.selectionStages) && payload.selectionStages.length > 0) {
        await tx.selectionStage.deleteMany({ where: { recruitmentId: recruitment.id } });
        await tx.selectionStage.createMany({
          data: payload.selectionStages.map((stageName, idx) => ({
            recruitmentId: recruitment.id,
            stageOrder: idx + 1,
            stageName,
          })),
        });
      }

      // Sync examination pattern if extracted
      if (payload.examPattern && tx.examPattern) {
        await tx.examPattern.deleteMany({ where: { recruitmentId: recruitment.id } });
        await tx.examPattern.create({
          data: {
            recruitmentId: recruitment.id,
            stageName: payload.examPattern.stageName || 'Written Examination',
            examMode: payload.examPattern.examMode ?? null,
            numberOfQuestions: payload.examPattern.numberOfQuestions ?? null,
            maxMarks: payload.examPattern.maxMarks ?? null,
            durationMinutes: payload.examPattern.durationMinutes ?? null,
            negativeMarking: payload.examPattern.negativeMarking ?? null,
            languageOptions: payload.examPattern.languageOptions ?? [],
          },
        });
      }

      // Sync subject-wise syllabus if extracted
      if (Array.isArray(payload.syllabusTopics) && payload.syllabusTopics.length > 0 && tx.examSyllabus) {
        await tx.examSyllabus.deleteMany({ where: { recruitmentId: recruitment.id } });
        await tx.examSyllabus.createMany({
          data: payload.syllabusTopics.map((topic) => ({
            recruitmentId: recruitment.id,
            stageName: topic.stageName || 'Written Examination',
            subjectName: topic.subjectName,
            topics: topic.topics ?? [],
            weightageMarks: topic.weightageMarks ?? null,
            syllabusPdfUrl: payload.syllabusPdfUrl ?? null,
          })),
        });
      }

      // Sync photo & signature presets for Android Photo Studio
      const docSpecs: Array<{
        recruitmentId: string;
        documentType: string;
        label: string;
        widthPx: number | null;
        heightPx: number | null;
        minSizeKb: number | null;
        maxSizeKb: number | null;
        allowedFormats: string[];
        backgroundRequirement: string | null;
      }> = [];
      if (payload.photoRequirements) {
        docSpecs.push({
          recruitmentId: recruitment.id,
          documentType: 'PHOTO',
          label: `${authority.code} Application Photograph`,
          widthPx: payload.photoRequirements.widthPx,
          heightPx: payload.photoRequirements.heightPx,
          minSizeKb: payload.photoRequirements.minSizeKb,
          maxSizeKb: payload.photoRequirements.maxSizeKb,
          allowedFormats:
            payload.photoRequirements.allowedFormats.length > 0
              ? payload.photoRequirements.allowedFormats
              : ['JPEG'],
          backgroundRequirement: payload.photoRequirements.backgroundOrInk,
        });
      }
      if (payload.signatureRequirements) {
        docSpecs.push({
          recruitmentId: recruitment.id,
          documentType: 'SIGNATURE',
          label: `${authority.code} Application Signature`,
          widthPx: payload.signatureRequirements.widthPx,
          heightPx: payload.signatureRequirements.heightPx,
          minSizeKb: payload.signatureRequirements.minSizeKb,
          maxSizeKb: payload.signatureRequirements.maxSizeKb,
          allowedFormats:
            payload.signatureRequirements.allowedFormats.length > 0
              ? payload.signatureRequirements.allowedFormats
              : ['JPEG'],
          backgroundRequirement: payload.signatureRequirements.backgroundOrInk,
        });
      }
      if (docSpecs.length > 0) {
        await tx.recruitmentDocument.deleteMany({ where: { recruitmentId: recruitment.id } });
        await tx.recruitmentDocument.createMany({ data: docSpecs });
      }

      // Sync official notification & application links
      await tx.officialLink.deleteMany({ where: { recruitmentId: recruitment.id } });
      const links: Array<{ recruitmentId: string; linkType: string; label: string; url: string }> =
        [];
      if (record.document?.originalUrl) {
        links.push({
          recruitmentId: recruitment.id,
          linkType: 'OFFICIAL_NOTIFICATION',
          label: 'Official Notification PDF',
          url: record.document.originalUrl,
        });
      }
      const applyUrl = payload.officialApplicationUrl || record.sourceUrl;
      if (applyUrl) {
        links.push({
          recruitmentId: recruitment.id,
          linkType: 'APPLY_ONLINE',
          label: `${authority.code} Official Portal`,
          url: applyUrl,
        });
      }
      if (links.length > 0) {
        await tx.officialLink.createMany({ data: links });
      }

      if (record.document) {
        await tx.officialNotice.create({
          data: {
            recruitmentId: recruitment.id,
            title: record.document.fileName,
            noticeUrl: record.document.originalUrl,
            sha256Hash: record.document.sha256Hash,
            retrievedAt: record.document.downloadedAt,
          },
        });
      }

      // Immutable logs & revisions
      await tx.verificationLog.create({
        data: {
          recruitmentId: recruitment.id,
          actorAdminId: adminId,
          fromState: existing ? existing.verificationState : VerificationState.VERIFIED,
          toState: VerificationState.PUBLISHED,
          comment:
            options.comment ??
            `Published from human-verified ExtractedRecord ${record.id}`,
        },
      });

      if (existing) {
        await tx.recruitmentUpdate.create({
          data: {
            recruitmentId: recruitment.id,
            revision: nextRevision,
            summary:
              options.revisionSummary ??
              `Updated from verified official revision (${record.id})`,
          },
        });
      }

      await tx.contentRevision.create({
        data: {
          entityType: 'RECRUITMENT',
          entityId: recruitment.id,
          revision: nextRevision,
          diffJson: {
            promotedFromExtractedRecordId: record.id,
            referenceNumber,
            totalVacancies: payload.totalVacancies ?? null,
            applicationDeadline: payload.applicationDeadline ?? null,
          } as Prisma.InputJsonValue,
          createdBy: adminId,
        },
      });

      // Mark ExtractedRecord & VerificationQueueItems as PUBLISHED
      await tx.extractedRecord.update({
        where: { id: record.id },
        data: {
          verificationState: VerificationState.PUBLISHED,
          linkedEntityId: recruitment.id,
        },
      });

      await tx.verificationQueueItem.updateMany({
        where: { extractedRecordId: record.id },
        data: {
          status: VerificationState.PUBLISHED,
          reviewerAdminId: adminId,
          verifiedAt: now,
        },
      });

      return {
        recruitment,
        categorySlug: category.slug,
        stateCodes: validStates.map((s) => s.code),
      };
    });

    await this.auditService.record({
      adminId,
      action: 'EXTRACTED_RECORD_PUBLISHED_TO_RECRUITMENT',
      entityType: 'Recruitment',
      entityId: result.recruitment.id,
      metadata: {
        extractedRecordId: record.id,
        authorityCode: authority.code,
        referenceNumber,
        revisionNumber: result.recruitment.revisionNumber,
      },
    });

    // Index into Typesense search immediately after PostgreSQL commit
    try {
      const closingTs =
        payload.applicationDeadline && isValidIsoDate(payload.applicationDeadline)
          ? Math.floor(new Date(`${payload.applicationDeadline}T23:59:59Z`).getTime() / 1000)
          : 0;
      await this.searchService.upsertRecruitment({
        id: result.recruitment.id,
        title: result.recruitment.title,
        reference_number: result.recruitment.referenceNumber,
        authority_code: authority.code,
        authority_name: authority.name,
        category: result.categorySlug,
        state_codes: result.stateCodes,
        qualification_summary: payload.educationalQualification ?? '',
        closing_at_ts: closingTs,
        vacancy_count: payload.totalVacancies ?? 0,
        verification_state: VerificationState.PUBLISHED,
      });
    } catch (err) {
      this.logger.warn(
        `Typesense upsert failed after publishing recruitment=${result.recruitment.id}: ${err instanceof Error ? err.message : String(err)}`,
      );
    }

    // Trigger deduplicated personalized FCM alert for interested subscribers
    try {
      await this.notificationDispatcher?.dispatchVerifiedUpdate({
        entityType: 'RECRUITMENT',
        entityId: result.recruitment.id,
        eventType: 'NEW_RECRUITMENT',
        revisionNumber: result.recruitment.revisionNumber,
        title: `${authority.code}: ${result.recruitment.title}`,
        body: payload.applicationDeadline
          ? `Verified recruitment published. Apply before ${payload.applicationDeadline}.`
          : `Verified official recruitment published on StudentHelper.`,
        authorityCode: authority.code,
        stateCodes: result.stateCodes,
        categorySlug: result.categorySlug,
        officialUrl: payload.officialApplicationUrl ?? record.sourceUrl,
      });
      await this.firestoreSync?.syncRecruitmentToFirestore(result.recruitment.id);
    } catch (err) {
      this.logger.warn(
        `Personalized FCM/Firestore sync failed for recruitment=${result.recruitment.id}: ${err instanceof Error ? err.message : String(err)}`,
      );
    }

    return {
      published: true,
      recruitmentId: result.recruitment.id,
      referenceNumber: result.recruitment.referenceNumber,
      revisionNumber: result.recruitment.revisionNumber,
      verificationState: result.recruitment.verificationState,
    };
  }

  /**
   * Publishes a reviewed RawArticle (e.g., PIB / official press release / approved RSS) into NewsArticle
   * with strict copyright compliance (short attributed summary <= 320 chars + original official URL).
   */
  async publishRawArticleToNews(
    rawArticleId: string,
    adminId: string,
    options: PublishRawNewsOptions = {},
  ) {
    const raw = await this.prisma.rawArticle.findUnique({
      where: { id: rawArticleId },
      include: { source: { include: { authority: true } } },
    });
    if (!raw) {
      throw new NotFoundException(`RawArticle '${rawArticleId}' not found.`);
    }

    if (raw.publishedNewsId) {
      throw new BadRequestException(
        `RawArticle '${rawArticleId}' has already been published as NewsArticle '${raw.publishedNewsId}'.`,
      );
    }

    const title = (options.headline?.trim() || raw.headline).slice(0, 240);
    const rawSummary = (options.shortSummary?.trim() || raw.shortSummary || raw.headline).trim();
    const attributedSummary = enforceCopyrightSafeSummary(rawSummary, raw.publisher);
    const categorySlug = normalizeNewsCategorySlug(options.categorySlug || raw.categorySlug);
    const stateCode = (options.stateCode?.trim() || raw.stateCode || 'IN').toUpperCase();

    const now = new Date();
    const publishedArticle = await this.prisma.$transaction(async (tx) => {
      const category = await tx.newsCategory.upsert({
        where: { slug: categorySlug },
        update: {},
        create: {
          slug: categorySlug,
          name: DEFAULT_NEWS_CATEGORY_NAMES[categorySlug] ?? formatSlugTitle(categorySlug),
        },
      });

      const existingSource = await tx.newsSource.findFirst({
        where: { name: raw.publisher },
      });
      const newsSource =
        existingSource ??
        (await tx.newsSource.create({
          data: {
            name: raw.publisher,
            officialUrl: raw.source.endpointUrl,
          },
        }));

      const article = await tx.newsArticle.create({
        data: {
          categoryId: category.id,
          sourceId: newsSource.id,
          title,
          summary: attributedSummary,
          sourceUrl: raw.originalUrl,
          stateCode,
          publishedAt: raw.publishedAt ?? now,
          retrievedAt: raw.retrievedAt,
          verificationState: VerificationState.PUBLISHED,
          revisionNumber: 1,
        },
      });

      await tx.rawArticle.update({
        where: { id: raw.id },
        data: {
          verificationState: VerificationState.PUBLISHED,
          publishedNewsId: article.id,
        },
      });

      await tx.contentRevision.create({
        data: {
          entityType: 'NEWS_ARTICLE',
          entityId: article.id,
          revision: 1,
          diffJson: {
            promotedFromRawArticleId: raw.id,
            publisher: raw.publisher,
            originalUrl: raw.originalUrl,
            categorySlug,
          } as Prisma.InputJsonValue,
          createdBy: adminId,
        },
      });

      return article;
    });

    await this.auditService.record({
      adminId,
      action: 'RAW_ARTICLE_PUBLISHED_TO_NEWS',
      entityType: 'NewsArticle',
      entityId: publishedArticle.id,
      metadata: {
        rawArticleId: raw.id,
        publisher: raw.publisher,
        categorySlug,
        stateCode,
      },
    });

    try {
      await this.searchService.upsertNewsArticle?.({
        id: publishedArticle.id,
        title: publishedArticle.title,
        summary: publishedArticle.summary,
        authority_name: raw.publisher,
        category_slug: categorySlug,
        state_code: stateCode,
        published_at_ts: Math.floor(publishedArticle.publishedAt.getTime() / 1000),
        verification_state: VerificationState.PUBLISHED,
      });
      await this.notificationDispatcher?.dispatchVerifiedUpdate({
        entityType: 'NEWS_ARTICLE',
        entityId: publishedArticle.id,
        eventType: 'NEW_NEWS',
        revisionNumber: 1,
        title: publishedArticle.title,
        body: publishedArticle.summary,
        authorityCode: raw.source.authority?.code,
        stateCodes: [stateCode],
        categorySlug,
        officialUrl: publishedArticle.sourceUrl,
      });
      await this.firestoreSync?.syncNewsArticleToFirestore(publishedArticle.id);
    } catch (err) {
      this.logger.warn(
        `Post-publish news distribution warning for article=${publishedArticle.id}: ${err instanceof Error ? err.message : String(err)}`,
      );
    }

    return {
      published: true,
      newsArticleId: publishedArticle.id,
      title: publishedArticle.title,
      summary: publishedArticle.summary,
      sourceUrl: publishedArticle.sourceUrl,
      verificationState: publishedArticle.verificationState,
    };
  }
}

export function enforceCopyrightSafeSummary(summary: string, publisher: string): string {
  const clean = summary.replace(/\s+/g, ' ').trim();
  const suffix = ` (Source: ${publisher.trim()})`;
  const hasAttribution = clean.toLowerCase().includes(publisher.trim().toLowerCase());
  const maxLen = 320;
  if (hasAttribution) {
    return clean.length <= maxLen ? clean : `${clean.slice(0, maxLen - 1).trim()}…`;
  }
  const budget = Math.max(40, maxLen - suffix.length);
  const body = clean.length <= budget ? clean : `${clean.slice(0, budget - 1).trim()}…`;
  return `${body}${suffix}`;
}

function normalizeNewsCategorySlug(raw: string): string {
  const slug = raw
    .trim()
    .toLowerCase()
    .replace(/[_\s]+/g, '-');
  if (slug in DEFAULT_NEWS_CATEGORY_NAMES) return slug;
  if (slug.includes('scheme')) return 'government-schemes';
  if (slug.includes('current')) return 'current-affairs';
  if (slug.includes('exam') || slug.includes('result') || slug.includes('admit')) {
    return 'examination-updates';
  }
  if (slug.includes('job') || slug.includes('vacanc')) return 'government-jobs';
  if (slug.includes('recruit')) return 'recruitment-news';
  if (slug.includes('educat')) return 'education-news';
  if (slug.includes('state')) return 'state-news';
  return 'important-announcements';
}

function formatSlugTitle(slug: string): string {
  return slug
    .split(/[-_]+/)
    .filter(Boolean)
    .map((w) => w.charAt(0).toUpperCase() + w.slice(1))
    .join(' ');
}

function isValidIsoDate(val: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(val)) return false;
  return !Number.isNaN(new Date(`${val}T00:00:00Z`).getTime());
}
