import { BadRequestException } from '@nestjs/common';
import { VerificationState } from '@prisma/client';
import {
  enforceCopyrightSafeSummary,
  PublishingService,
} from '../src/modules/verification/publishing.service';

describe('Milestone 9: Recruitment & News Publishing Pipeline', () => {
  it('refuses to publish an ExtractedRecord that has not been human-verified (VERIFIED)', async () => {
    const mockPrisma = {
      extractedRecord: {
        findUnique: jest.fn(async () => ({
          id: 'rec-unverified',
          authorityCode: 'SSC',
          verificationState: VerificationState.PENDING_REVIEW,
          structuredPayload: {},
        })),
      },
    };

    const service = new PublishingService(
      mockPrisma as never,
      { record: jest.fn() } as never,
      { upsertRecruitment: jest.fn() } as never,
    );

    await expect(
      service.publishVerifiedExtractedRecord('rec-unverified', 'admin-1'),
    ).rejects.toThrow(BadRequestException);
  });

  it('atomically promotes a VERIFIED ExtractedRecord into normalized recruitment tables, logs audit, and indexes Typesense', async () => {
    const createdTables: string[] = [];
    const searchUpsert = jest.fn(async () => ({}));
    const auditRecord = jest.fn(async () => ({}));

    const mockTx = {
      recruitmentCategory: {
        upsert: jest.fn(async () => ({ id: 'cat-1', slug: 'central-govt' })),
      },
      recruitment: {
        findUnique: jest.fn(async () => null),
        create: jest.fn(async ({ data }) => {
          createdTables.push('recruitment');
          return { id: 'pub-rec-1', ...data };
        }),
      },
      state: {
        findMany: jest.fn(async () => [{ code: 'IN' }]),
      },
      recruitmentState: {
        deleteMany: jest.fn(async () => ({})),
        createMany: jest.fn(async () => {
          createdTables.push('recruitment_states');
          return { count: 1 };
        }),
      },
      recruitmentDate: {
        deleteMany: jest.fn(async () => ({})),
        createMany: jest.fn(async () => {
          createdTables.push('recruitment_dates');
          return { count: 2 };
        }),
      },
      vacancyTotal: {
        deleteMany: jest.fn(async () => ({})),
        create: jest.fn(async () => {
          createdTables.push('vacancy_totals');
          return {};
        }),
      },
      ageRule: {
        deleteMany: jest.fn(async () => ({})),
        create: jest.fn(async () => {
          createdTables.push('age_rules');
          return {};
        }),
      },
      ageRelaxation: {
        deleteMany: jest.fn(async () => ({})),
        createMany: jest.fn(async () => {
          createdTables.push('age_relaxations');
          return { count: 2 };
        }),
      },
      qualificationRule: {
        deleteMany: jest.fn(async () => ({})),
        create: jest.fn(async () => {
          createdTables.push('qualification_rules');
          return {};
        }),
      },
      applicationFee: {
        deleteMany: jest.fn(async () => ({})),
        createMany: jest.fn(async () => {
          createdTables.push('application_fees');
          return { count: 1 };
        }),
      },
      selectionStage: {
        deleteMany: jest.fn(async () => ({})),
        createMany: jest.fn(async () => {
          createdTables.push('selection_stages');
          return { count: 2 };
        }),
      },
      recruitmentDocument: {
        deleteMany: jest.fn(async () => ({})),
        createMany: jest.fn(async () => {
          createdTables.push('recruitment_documents');
          return { count: 2 };
        }),
      },
      officialLink: {
        deleteMany: jest.fn(async () => ({})),
        createMany: jest.fn(async () => {
          createdTables.push('official_links');
          return { count: 2 };
        }),
      },
      officialNotice: {
        create: jest.fn(async () => {
          createdTables.push('official_notices');
          return {};
        }),
      },
      verificationLog: {
        create: jest.fn(async () => {
          createdTables.push('verification_logs');
          return {};
        }),
      },
      contentRevision: {
        create: jest.fn(async () => {
          createdTables.push('content_revisions');
          return {};
        }),
      },
      extractedRecord: {
        update: jest.fn(async () => ({})),
      },
      verificationQueueItem: {
        updateMany: jest.fn(async () => ({ count: 1 })),
      },
    };

    const mockPrisma = {
      extractedRecord: {
        findUnique: jest.fn(async () => ({
          id: 'ext-1',
          authorityCode: 'SSC',
          referenceNumber: 'SSC/CGL/2026/01',
          title: 'Combined Graduate Level Examination 2026',
          sourceUrl: 'https://ssc.gov.in/apply',
          stateCodes: ['IN'],
          verificationState: VerificationState.VERIFIED,
          document: {
            id: 'doc-1',
            fileName: 'ssc-cgl-2026.pdf',
            originalUrl: 'https://ssc.gov.in/notice.pdf',
            sha256Hash: 'sha256-doc',
            downloadedAt: new Date('2026-06-15T00:00:00Z'),
          },
          evidence: [],
          structuredPayload: {
            recruitmentTitle: 'Combined Graduate Level Examination 2026',
            notificationNumber: 'SSC/CGL/2026/01',
            totalVacancies: 14582,
            categoryWiseVacancies: [{ category: 'UR', count: 6200 }],
            applicationStartDate: '2026-06-15',
            applicationDeadline: '2026-07-14',
            minAgeYears: 18,
            maxAgeYears: 30,
            ageCutoffDate: '2026-08-01',
            categoryRelaxations: [
              { categoryCode: 'SC', relaxationYears: 5 },
              { categoryCode: 'OBC', relaxationYears: 3 },
            ],
            educationalQualification: "Bachelor's Degree",
            requiredSubjects: 'Any Stream',
            applicationFees: [{ categoryLabel: 'General/OBC', amountInr: 100 }],
            selectionStages: ['Tier-I', 'Tier-II'],
            salaryPayScale: 'Level-7 (Rs. 44,900 - 1,42,400)',
            photoRequirements: {
              widthPx: 200,
              heightPx: 230,
              minSizeKb: 20,
              maxSizeKb: 50,
              backgroundOrInk: 'white background',
              allowedFormats: ['JPEG'],
            },
            signatureRequirements: {
              widthPx: 140,
              heightPx: 60,
              minSizeKb: 10,
              maxSizeKb: 20,
              backgroundOrInk: 'black ink',
              allowedFormats: ['JPEG'],
            },
            officialApplicationUrl: 'https://ssc.gov.in/apply',
          },
        })),
      },
      recruitmentAuthority: {
        findUnique: jest.fn(async () => ({
          id: 'auth-ssc',
          code: 'SSC',
          name: 'Staff Selection Commission',
        })),
      },
      $transaction: jest.fn(async (fn) => fn(mockTx)),
    };

    const service = new PublishingService(
      mockPrisma as never,
      { record: auditRecord } as never,
      { upsertRecruitment: searchUpsert } as never,
    );

    const res = await service.publishVerifiedExtractedRecord('ext-1', 'admin-pub-1');

    expect(res.published).toBe(true);
    expect(res.recruitmentId).toBe('pub-rec-1');
    expect(res.verificationState).toBe(VerificationState.PUBLISHED);
    expect(createdTables).toEqual(
      expect.arrayContaining([
        'recruitment',
        'recruitment_states',
        'recruitment_dates',
        'vacancy_totals',
        'age_rules',
        'age_relaxations',
        'qualification_rules',
        'application_fees',
        'selection_stages',
        'recruitment_documents',
        'official_links',
        'official_notices',
        'verification_logs',
        'content_revisions',
      ]),
    );
    expect(auditRecord).toHaveBeenCalledWith(
      expect.objectContaining({
        action: 'EXTRACTED_RECORD_PUBLISHED_TO_RECRUITMENT',
        entityId: 'pub-rec-1',
      }),
    );
    expect(searchUpsert).toHaveBeenCalledWith(
      expect.objectContaining({
        id: 'pub-rec-1',
        authority_code: 'SSC',
        vacancy_count: 14582,
        verification_state: VerificationState.PUBLISHED,
      }),
    );
  });

  it('publishes RawArticle into NewsArticle with strict copyright-safe attributed summary and prevents double publishing', async () => {
    const summary = enforceCopyrightSafeSummary('Long article text '.repeat(40), 'Press Information Bureau');
    expect(summary.length).toBeLessThanOrEqual(320);
    expect(summary).toContain('Source: Press Information Bureau');

    const auditRecord = jest.fn(async () => ({}));
    const mockTx = {
      newsCategory: {
        upsert: jest.fn(async ({ create }) => ({ id: 'ncat-1', ...create })),
      },
      newsSource: {
        findFirst: jest.fn(async () => null),
        create: jest.fn(async ({ data }) => ({ id: 'nsrc-1', ...data })),
      },
      newsArticle: {
        create: jest.fn(async ({ data }) => ({ id: 'news-1', ...data })),
      },
      rawArticle: { update: jest.fn(async () => ({})) },
      contentRevision: { create: jest.fn(async () => ({})) },
    };

    const mockPrisma = {
      rawArticle: {
        findUnique: jest
          .fn()
          .mockResolvedValueOnce({
            id: 'raw-1',
            headline: 'Cabinet approves new Central Recruitment Drive 2026',
            shortSummary: 'Official PIB announcement covering recruitment schedule.',
            publisher: 'Press Information Bureau',
            originalUrl: 'https://pib.gov.in/PressReleasePage.aspx?PRID=12345',
            stateCode: 'IN',
            categorySlug: 'government_jobs',
            publishedAt: new Date('2026-06-15T00:00:00Z'),
            retrievedAt: new Date('2026-06-15T01:00:00Z'),
            publishedNewsId: null,
            source: { endpointUrl: 'https://pib.gov.in/RssMain.aspx', authority: { code: 'PIB' } },
          })
          .mockResolvedValueOnce({
            id: 'raw-already',
            publishedNewsId: 'news-existing',
          }),
      },
      $transaction: jest.fn(async (fn) => fn(mockTx)),
    };

    const service = new PublishingService(
      mockPrisma as never,
      { record: auditRecord } as never,
      { upsertRecruitment: jest.fn() } as never,
    );

    const published = await service.publishRawArticleToNews('raw-1', 'admin-news-1');
    expect(published.published).toBe(true);
    expect(published.newsArticleId).toBe('news-1');
    expect(published.summary).toContain('Source: Press Information Bureau');
    expect(auditRecord).toHaveBeenCalledWith(
      expect.objectContaining({ action: 'RAW_ARTICLE_PUBLISHED_TO_NEWS', entityId: 'news-1' }),
    );

    await expect(service.publishRawArticleToNews('raw-already', 'admin-news-1')).rejects.toThrow(
      BadRequestException,
    );
  });
});
