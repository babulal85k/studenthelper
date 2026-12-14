import { CollectorType, ProposedAuthorityStatus, VerificationState } from '@prisma/client';
import {
  extractDeterministicRecruitment,
  splitExtractedPages,
} from '../src/modules/ai-extraction/ai-extraction.service';
import { validateAndSanitizeExtraction } from '../src/modules/ai-extraction/ai-extraction.schema';
import { CollectorRegistryService } from '../src/modules/collectors/base/collector-registry.service';
import {
  assertSafeExternalHttpsUrl,
  isPathAllowedByRobotsTxt,
} from '../src/modules/collectors/base/http-fetch.client';
import { detectUnknownOfficialAuthorities } from '../src/modules/collectors/base/unknown-authority.detector';
import {
  compareDocumentVersions,
  matchCandidateAgainstExisting,
} from '../src/modules/deduplication/change-detector.engine';
import {
  evaluateStrictBulkApprovalCriteria,
  ExamDiscoveryService,
} from '../src/modules/exam-discovery/exam-discovery.service';
import { CollectorRunnerService } from '../src/modules/collectors/base/collector-runner.service';

describe('Automatic Exam Discovery & Information Engine', () => {
  describe('1. Nationwide Sector Adapters & Unknown Authority Discovery', () => {
    it('registers and resolves all nationwide sector adapters (Banking, Defence, State SSC, Forest, Health, Engineering)', () => {
      const registry = new CollectorRegistryService();
      const expectedKeys = [
        'BANKING_PORTAL',
        'DEFENCE_PORTAL',
        'STATE_SSC_PORTAL',
        'FOREST_DEPT_PORTAL',
        'HEALTH_DEPT_PORTAL',
        'ENGINEERING_TECHNICAL_PORTAL',
        'STATE_PSC_PORTAL',
        'STATE_POLICE_PORTAL',
        'STATE_TEACHING_PORTAL',
        'UPSC_OFFICIAL',
        'SSC_OFFICIAL',
        'RRB_OFFICIAL',
      ];

      for (const key of expectedKeys) {
        const adapter = registry.resolve(key, CollectorType.AUTHORIZED_WEBSITE_MONITOR);
        expect(adapter).not.toBeNull();
        expect(adapter?.adapterKey).toBe(key);
      }
    });

    it('discovers notices via nationwide Banking and Health sector adapters', async () => {
      const registry = new CollectorRegistryService();
      const banking = registry.resolve('BANKING_PORTAL', CollectorType.AUTHORIZED_WEBSITE_MONITOR)!;
      const health = registry.resolve('HEALTH_DEPT_PORTAL', CollectorType.AUTHORIZED_WEBSITE_MONITOR)!;

      const bankRes = await banking.collect({
        sourceId: 'src-ibps',
        authorityCode: 'IBPS',
        authorityName: 'IBPS',
        stateCode: 'IN',
        sourceCategory: 'RECRUITMENT',
        endpointUrl: 'https://ibps.in/crp-po',
        accessPolicy: 'PUBLIC_OFFICIAL_HTTPS',
        fetcher: {
          fetchText: async () => ({
            status: 200,
            notModified: false,
            contentType: 'text/html',
            etag: '"v1"',
            lastModified: null,
            body: `<html><body>
              <a href="https://ibps.in/notices/CRP-PO-XV-2026.pdf">CRP PO/MT-XV Recruitment Notification 2026</a>
            </body></html>`,
          }),
        },
      });
      expect(bankRes.candidates).toHaveLength(1);
      expect(bankRes.candidates[0].documents).toHaveLength(1);

      const healthRes = await health.collect({
        sourceId: 'src-aiims',
        authorityCode: 'AIIMS',
        authorityName: 'AIIMS',
        stateCode: 'IN',
        sourceCategory: 'RECRUITMENT',
        endpointUrl: 'https://www.aiimsexams.ac.in',
        accessPolicy: 'PUBLIC_OFFICIAL_HTTPS',
        fetcher: {
          fetchText: async () => ({
            status: 200,
            notModified: false,
            contentType: 'text/html',
            etag: null,
            lastModified: null,
            body: `<html><body>
              <a href="https://www.aiimsexams.ac.in/pdf/NORCET-9-2026.pdf">NORCET-9 Nursing Officer Recruitment Advertisement 2026</a>
            </body></html>`,
          }),
        },
      });
      expect(healthRes.candidates).toHaveLength(1);
      expect(healthRes.candidates[0].referenceNumber).toContain('NORCET');
    });

    it('detects unknown official .gov.in / .nic.in authorities and proposes them without auto-registering', () => {
      const proposals = detectUnknownOfficialAuthorities(
        [
          {
            referenceNumber: 'NEW-01',
            title: 'Chhattisgarh Forest Department Van Rakshak Recruitment 2026',
            noticeUrl: 'https://newforestboard.cg.gov.in/notices/vanrakshak-2026.pdf',
            noticeType: 'RECRUITMENT',
            stateCodes: ['CG'],
            documents: [],
            contentHash: 'hash-1',
          },
          {
            referenceNumber: 'KNOWN-01',
            title: 'SSC CGL 2026',
            noticeUrl: 'https://ssc.gov.in/notices/cgl.pdf',
            noticeType: 'RECRUITMENT',
            stateCodes: ['IN'],
            documents: [],
            contentHash: 'hash-2',
          },
        ],
        new Set(['ssc.gov.in']),
        'IN',
      );

      expect(proposals).toHaveLength(1);
      expect(proposals[0].domain).toBe('newforestboard.cg.gov.in');
      expect(proposals[0].stateCode).toBe('CG');
    });
  });

  describe('2. Security: SSRF Protection & Robots.txt Compliance', () => {
    it('blocks private IP ranges, loopback, non-HTTPS, and internal hostnames', () => {
      expect(() => assertSafeExternalHttpsUrl('http://ssc.gov.in')).toThrow();
      expect(() => assertSafeExternalHttpsUrl('https://localhost:4000/secret')).toThrow();
      expect(() => assertSafeExternalHttpsUrl('https://169.254.169.254/latest/meta-data')).toThrow();
      expect(() => assertSafeExternalHttpsUrl('https://10.0.0.5/internal')).toThrow();
      expect(() => assertSafeExternalHttpsUrl('https://db.service.internal')).toThrow();
      expect(assertSafeExternalHttpsUrl('https://upsc.gov.in/whats-new').hostname).toBe('upsc.gov.in');
    });

    it('enforces robots.txt Disallow and Allow rules cleanly', () => {
      const robots = `
        User-agent: *
        Disallow: /private/
        Disallow: /admin
        Allow: /private/public-notices/
      `;
      expect(isPathAllowedByRobotsTxt(robots, '/notices/exam.pdf')).toBe(true);
      expect(isPathAllowedByRobotsTxt(robots, '/private/secret.pdf')).toBe(false);
      expect(isPathAllowedByRobotsTxt(robots, '/private/public-notices/advt.pdf')).toBe(true);
      expect(isPathAllowedByRobotsTxt(robots, '/admin/login')).toBe(false);
    });
  });

  describe('3. Full Exam Structured Extraction, Field Validation & Anti-Hallucination', () => {
    it('extracts complete exam details including pattern, syllabus, dates, physical standards, and evidence', () => {
      const samplePdfText = `
--- PAGE 1 ---
Staff Selection Commission
Advt. No. SSC-CGL-02/2026
Name of Examination: Combined Graduate Level Examination 2026
Total Vacancies: 14500
Starting Date of Online Application: 10-05-2026
Last Date for submission of online applications: 12-06-2026
Last Date for online Fee Payment: 14-06-2026
Date of Computer Based Examination: 15-09-2026
Mode of Application: Online
Nationality: Citizen of India
Age Limit: 18 to 32 years
Age as on: 01-08-2026
Essential Educational Qualification: Bachelor Degree from a recognized University
General Rs. 100
SC/ST exempted
Pay Scale: Level-7 (Rs. 44,900 - 1,42,400)
Official Website: https://ssc.gov.in/apply
--- PAGE 2 ---
Selection Process: Computer Based Test (CBT), Tier-I, Tier-II, Document Verification
Total Questions: 100
Maximum Marks: 200
Duration: 60 minutes
Negative Marking: 0.50 marks for each wrong answer
Languages: English and Hindi
General Intelligence & Reasoning: Analogies, Coding-Decoding, Number Series
Quantitative Aptitude: Percentage, Ratio, Trigonometry, Algebra
Physical Standard Test: Height: 157.5 cm for male candidates
      `;

      const pages = splitExtractedPages(samplePdfText);
      const { raw, evidence } = extractDeterministicRecruitment(pages, 'PDF_TEXT');
      const validated = validateAndSanitizeExtraction(raw, evidence, samplePdfText);

      expect(validated.payload.recruitmentYear).toBe(2026);
      expect(validated.payload.totalVacancies).toBe(14500);
      expect(validated.payload.applicationStartDate).toBe('2026-05-10');
      expect(validated.payload.applicationDeadline).toBe('2026-06-12');
      expect(validated.payload.feePaymentDeadline).toBe('2026-06-14');
      expect(validated.payload.examDate).toBe('2026-09-15');
      expect(validated.payload.applicationMethod).toBe('ONLINE');
      expect(validated.payload.nationalityRequirements).toContain('Citizen of India');
      expect(validated.payload.physicalStandards).toContain('157.5 cm');
      expect(validated.payload.examPattern?.numberOfQuestions).toBe(100);
      expect(validated.payload.examPattern?.maxMarks).toBe(200);
      expect(validated.payload.examPattern?.durationMinutes).toBe(60);
      expect(validated.payload.syllabusTopics?.length).toBeGreaterThanOrEqual(2);
      expect(validated.evidence.every((e) => e.pageNumber !== null)).toBe(true);
    });

    it('strips ungrounded AI claims to null so AI never invents missing exam details', () => {
      const sourceText = 'Official Notice: CGPSC State Service Examination 2026. Official Website: https://psc.cg.gov.in';
      const validated = validateAndSanitizeExtraction(
        {
          recruitmentTitle: 'CGPSC State Service Examination 2026',
          totalVacancies: 9999,
          applicationDeadline: '2026-12-31',
        },
        [
          {
            fieldName: 'totalVacancies',
            originalValue: '9999',
            pageNumber: 1,
            supportingText: 'Invented quote not in source',
            extractionMethod: 'AI_STRUCTURED',
            confidenceScore: 0.99,
          },
          {
            fieldName: 'applicationDeadline',
            originalValue: '2026-12-31',
            pageNumber: 1,
            supportingText: 'Fabricated deadline',
            extractionMethod: 'AI_STRUCTURED',
            confidenceScore: 0.99,
          },
        ],
        sourceText,
      );

      expect(validated.payload.totalVacancies).toBeNull();
      expect(validated.payload.applicationDeadline).toBeNull();
      expect(validated.validationWarnings.length).toBeGreaterThanOrEqual(2);
    });
  });

  describe('4. Deduplication by Recruitment Year & Document Version Comparison', () => {
    it('prevents collapsing different recruitment years (2025 vs 2026) while matching revised notifications', () => {
      const existing2025 = {
        id: 'rec-2025',
        entityType: 'EXTRACTED_RECORD' as const,
        authorityCode: 'UPSC',
        referenceNumber: 'ADVT-2025',
        recruitmentYear: 2025,
        title: 'Civil Services Preliminary Examination',
        officialUrl: 'https://upsc.gov.in/cse-2025.pdf',
        pdfHash: 'pdf-2025',
        contentHash: 'c-2025',
        publicationDate: '2025-02-01',
        structuredPayload: { totalVacancies: 979 },
      };

      const incoming2026 = {
        ...existing2025,
        id: 'rec-2026',
        referenceNumber: 'ADVT-2026',
        recruitmentYear: 2026,
        officialUrl: 'https://upsc.gov.in/cse-2026.pdf',
        pdfHash: 'pdf-2026',
        contentHash: 'c-2026',
        publicationDate: '2026-02-01',
      };

      const matchDifferentYear = matchCandidateAgainstExisting(incoming2026, [existing2025]);
      expect(matchDifferentYear.classification).toBe('NEW_RECORD');

      const sameRefRevised = {
        ...existing2025,
        id: 'rec-2025-corrigendum',
        pdfHash: 'pdf-2025-v2',
        contentHash: 'c-2025-v2',
        structuredPayload: { totalVacancies: 1050 },
      };
      const matchRevision = matchCandidateAgainstExisting(sameRefRevised, [existing2025]);
      expect(matchRevision.classification).toBe('REVISION_MATCH');
      expect(matchRevision.matchedBy).toBe('REFERENCE_NUMBER');
    });

    it('compares revised document versions and identifies exact changed fields', () => {
      const diff = compareDocumentVersions(
        'Total Vacancies: 500\nLast Date: 2026-06-01',
        'Total Vacancies: 650\nLast Date: 2026-06-15\nCorrigendum Issued',
        { totalVacancies: 500, applicationDeadline: '2026-06-01' },
        { totalVacancies: 650, applicationDeadline: '2026-06-15' },
      );

      expect(diff.hasChanges).toBe(true);
      expect(diff.changedFields.map((c) => c.field)).toEqual(
        expect.arrayContaining(['totalVacancies', 'applicationDeadline']),
      );
      expect(diff.addedLinesCount).toBeGreaterThan(0);
    });
  });

  describe('5. Strict Bulk Approval, Draft Persistence, Unpublish & Exponential Backoff', () => {
    it('enforces strict verification rules for bulk approval and blocks low-confidence/incomplete records', () => {
      const passing = evaluateStrictBulkApprovalCriteria({
        status: VerificationState.PENDING_REVIEW,
        overallConfidence: 0.91,
        missingFields: ['photoRequirements'],
        sourceUrl: 'https://ssc.gov.in/notice.pdf',
        evidenceCount: 5,
        highConfidenceEvidenceCount: 5,
        documentSafetyScanPassed: true,
      });
      expect(passing.eligible).toBe(true);

      const failing = evaluateStrictBulkApprovalCriteria({
        status: VerificationState.PENDING_REVIEW,
        overallConfidence: 0.62,
        missingFields: ['applicationDeadline', 'officialApplicationUrl'],
        sourceUrl: 'http://insecure.example',
        evidenceCount: 2,
        highConfidenceEvidenceCount: 1,
        documentSafetyScanPassed: false,
      });
      expect(failing.eligible).toBe(false);
      expect(failing.reasons.length).toBeGreaterThanOrEqual(4);
    });

    it('never silently overwrites a PUBLISHED recruitment during autoUpsertDraftExam (queues revision + admin alert)', async () => {
      const createRevision = jest.fn().mockResolvedValue({ id: 'rev-1' });
      const createAlert = jest.fn().mockResolvedValue({ id: 'alert-1' });
      const mockPrisma = {
        extractedRecord: {
          findUnique: jest.fn().mockResolvedValue({
            id: 'ext-1',
            sourceId: 'src-1',
            authorityCode: 'SSC',
            referenceNumber: 'SSC-2026-01',
            title: 'SSC CGL 2026 Revised',
            overallConfidence: 0.9,
            structuredPayload: { totalVacancies: 15000 },
          }),
        },
        recruitmentAuthority: {
          findUnique: jest.fn().mockResolvedValue({ id: 'auth-1', code: 'SSC', category: 'SSC' }),
        },
        $transaction: jest.fn(async (fn: (tx: unknown) => Promise<unknown>) =>
          fn({
            recruitmentCategory: { upsert: jest.fn().mockResolvedValue({ id: 'cat-1' }) },
            recruitment: {
              findUnique: jest.fn().mockResolvedValue({
                id: 'rec-live-1',
                verificationState: VerificationState.PUBLISHED,
                revisionNumber: 1,
              }),
            },
            contentRevision: { create: createRevision },
            adminAlert: { create: createAlert },
          }),
        ),
      };

      const service = new ExamDiscoveryService(
        mockPrisma as never,
        {} as never,
        {} as never,
        { record: jest.fn() } as never,
      );

      const res = await service.autoUpsertDraftExam('ext-1');
      expect(res).toEqual({ action: 'REVISION_QUEUED', recruitmentId: 'rec-live-1', revision: 2 });
      expect(createRevision).toHaveBeenCalledTimes(1);
      expect(createAlert).toHaveBeenCalledTimes(1);
    });

    it('unpublishes a recruitment safely, writes audit log, and removes from Typesense search', async () => {
      const auditRecord = jest.fn().mockResolvedValue(undefined);
      const deleteSearch = jest.fn().mockResolvedValue(undefined);
      const mockPrisma = {
        recruitment: {
          findUnique: jest.fn().mockResolvedValue({
            id: 'rec-1',
            verificationState: VerificationState.PUBLISHED,
            isCancelled: false,
          }),
        },
        $transaction: jest.fn(async (fn: (tx: unknown) => Promise<unknown>) =>
          fn({
            recruitment: {
              update: jest.fn().mockResolvedValue({
                id: 'rec-1',
                verificationState: VerificationState.WITHDRAWN,
              }),
            },
            verificationLog: { create: jest.fn().mockResolvedValue({ id: 'log-1' }) },
          }),
        ),
      };

      const service = new ExamDiscoveryService(
        mockPrisma as never,
        {} as never,
        {} as never,
        { record: auditRecord } as never,
        { removeRecruitment: deleteSearch } as never,
      );

      const res = await service.unpublishRecruitment('rec-1', 'admin-1', 'Cancelled by board');
      expect(res.verificationState).toBe(VerificationState.WITHDRAWN);
      expect(auditRecord).toHaveBeenCalledTimes(1);
      expect(deleteSearch).toHaveBeenCalledWith('rec-1');
    });

    it('approves a proposed unknown authority and registers both RecruitmentAuthority and Source', async () => {
      const auditRecord = jest.fn().mockResolvedValue(undefined);
      const mockPrisma = {
        proposedAuthority: {
          findUnique: jest.fn().mockResolvedValue({
            id: 'prop-1',
            proposedCode: 'CG_FOREST_NEW',
            proposedName: 'CG Forest Recruitment Board',
            domain: 'forestnew.cg.gov.in',
            officialWebsiteUrl: 'https://forestnew.cg.gov.in',
            stateCode: 'CG',
            category: 'OTHER',
            status: ProposedAuthorityStatus.PENDING,
          }),
        },
        $transaction: jest.fn(async (fn: (tx: unknown) => Promise<unknown>) =>
          fn({
            state: { findUnique: jest.fn().mockResolvedValue({ code: 'CG' }) },
            recruitmentAuthority: {
              upsert: jest.fn().mockResolvedValue({ id: 'auth-new', code: 'CG_FOREST_NEW' }),
            },
            source: { create: jest.fn().mockResolvedValue({ id: 'src-new' }) },
            proposedAuthority: {
              update: jest.fn().mockResolvedValue({
                id: 'prop-1',
                status: ProposedAuthorityStatus.APPROVED,
              }),
            },
          }),
        ),
      };

      const service = new ExamDiscoveryService(
        mockPrisma as never,
        {} as never,
        {} as never,
        { record: auditRecord } as never,
      );

      const res = await service.reviewProposedAuthority('prop-1', 'APPROVE', 'admin-1');
      expect(res.proposal.status).toBe(ProposedAuthorityStatus.APPROVED);
      expect(res.authority?.code).toBe('CG_FOREST_NEW');
      expect(res.source?.id).toBe('src-new');
      expect(auditRecord).toHaveBeenCalledTimes(1);
    });

    it('applies exponential backoff in CollectorRunnerService.runDueSources for failing sources', async () => {
      const now = Date.now();
      const runner = new CollectorRunnerService(
        {
          source: {
            findMany: jest.fn().mockResolvedValue([
              {
                id: 'src-healthy-due',
                collectionIntervalMinutes: 30,
                lastCheckedAt: new Date(now - 35 * 60 * 1000),
                consecutiveFailures: 0,
              },
              {
                id: 'src-failing-backed-off',
                collectionIntervalMinutes: 30,
                lastCheckedAt: new Date(now - 45 * 60 * 1000), // needs 30 * 4 = 120 min backoff
                consecutiveFailures: 3,
              },
            ]),
          },
        } as never,
        new CollectorRegistryService(),
        {} as never,
      );

      const runSpy = jest.spyOn(runner, 'runSource').mockResolvedValue({
        sourceId: 'src-healthy-due',
        runId: 'run-1',
        status: 'SUCCESS' as never,
        notModified: true,
        itemsFetched: 0,
        newItemsCount: 0,
        duplicateCount: 0,
        documentsDiscovered: 0,
        durationMs: 10,
      });

      const out = await runner.runDueSources();
      expect(out.evaluated).toBe(2);
      expect(out.executed).toBe(1);
      expect(runSpy).toHaveBeenCalledWith('src-healthy-due');
      expect(runSpy).not.toHaveBeenCalledWith('src-failing-backed-off');
    });
  });
});
