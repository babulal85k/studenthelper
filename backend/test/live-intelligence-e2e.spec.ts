import { ChangeEventType, ExtractionStatus, VerificationState } from '@prisma/client';
import { validateAndSanitizeExtraction } from '../src/modules/ai-extraction/ai-extraction.schema';
import {
  extractDeterministicRecruitment,
  splitExtractedPages,
} from '../src/modules/ai-extraction/ai-extraction.service';
import {
  detectStructuredChanges,
  matchCandidateAgainstExisting,
} from '../src/modules/deduplication/change-detector.engine';
import { DocumentSecurityValidator } from '../src/modules/documents-ingestion/document-security.validator';
import { matchesUserPreferences } from '../src/modules/notifications/notification-dispatcher.service';
import { PublishingService } from '../src/modules/verification/publishing.service';
import { VerificationCenterService } from '../src/modules/verification/verification-center.service';

/**
 * End-to-End acceptance test chaining the entire StudentHelper Live Information Aggregation
 * and Government Recruitment Intelligence Engine from raw official PDF bytes through
 * human verification, atomic publication, Typesense indexing, and personalized FCM filtering.
 */
describe('Milestone 14: End-to-End Live Intelligence Pipeline Acceptance', () => {
  it('executes safe PDF validation -> structured extraction -> deduplication -> human verification -> atomic publishing -> personalized alert filtering', async () => {
    // 1. Safe binary PDF validation (blocks disguised/scripted PDFs; accepts clean PDF)
    const validator = new DocumentSecurityValidator();
    const safePdfBytes = Buffer.from(
      '%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\ntrailer\n<< /Root 1 0 R >>\n%%EOF',
      'utf-8',
    );
    const scan = validator.assertSafeOrThrow(safePdfBytes, 'application/pdf');
    expect(scan.detectedMimeType).toBe('application/pdf');
    expect(scan.sha256Hash).toHaveLength(64);

    const maliciousPdf = Buffer.from('%PDF-1.4\n/JavaScript (app.alert(1))\n%%EOF', 'utf-8');
    expect(() => validator.assertSafeOrThrow(maliciousPdf, 'application/pdf')).toThrow();

    // 2. Multi-page PDF text -> AI/deterministic structured extraction with page-level evidence
    const extractedText = `--- PAGE 1 ---
Advertisement No: CGPSC/SSE/2026/01
Name of Examination: Chhattisgarh State Service Examination 2026
Department: Chhattisgarh Public Service Commission
Total Vacancies: 242
Starting Date of Online Application: 01/07/2026
Last Date for submission of online applications: 31/07/2026
Official Website: https://psc.cg.gov.in/apply

--- PAGE 2 ---
Age Limit: 21 to 35 years
Age Cutoff Date: 01/01/2026
Essential Educational Qualification: Bachelor's Degree from a recognized university.
Pay Scale: Level-12 (Rs. 56,100 to Rs. 1,77,500)
Selection Procedure: Preliminary Examination, Main Examination, and Interview.
Passport size photograph requirements: 200x230 px, 20 KB to 50 KB in JPEG format with white background.
Signature requirements: 140x60 px, 10 KB to 20 KB in JPEG format with black ink on white paper.
`;
    const pages = splitExtractedPages(extractedText);
    const det = extractDeterministicRecruitment(pages, 'PDF_TEXT');
    const validated = validateAndSanitizeExtraction(det.raw, det.evidence, extractedText);

    expect(validated.payload.notificationNumber).toBe('CGPSC/SSE/2026/01');
    expect(validated.payload.totalVacancies).toBe(242);
    expect(validated.payload.applicationDeadline).toBe('2026-07-31');
    expect(validated.evidence.find((e) => e.fieldName === 'ageCutoffDate')?.pageNumber).toBe(2);

    // 3. Deduplication & Change Detection against a prior revision (simulating a deadline extension corrigendum)
    const originalFp = {
      id: 'ext-v1',
      entityType: 'EXTRACTED_RECORD' as const,
      authorityCode: 'CGPSC',
      referenceNumber: validated.payload.notificationNumber,
      title: validated.payload.recruitmentTitle!,
      officialUrl: validated.payload.officialApplicationUrl!,
      pdfHash: scan.sha256Hash,
      contentHash: 'hash-v1',
      publicationDate: '2026-07-01',
      structuredPayload: validated.payload as unknown as Record<string, unknown>,
    };
    const extendedFp = {
      ...originalFp,
      id: 'ext-v2',
      pdfHash: 'different-pdf-sha',
      contentHash: 'hash-v2',
      structuredPayload: {
        ...originalFp.structuredPayload,
        applicationDeadline: '2026-08-15',
      },
    };

    const match = matchCandidateAgainstExisting(extendedFp, [originalFp]);
    expect(match.classification).toBe('REVISION_MATCH');
    expect(match.matchedBy).toBe('REFERENCE_NUMBER');
    const changes = detectStructuredChanges(extendedFp, originalFp);
    expect(changes.map((c) => c.changeType)).toContain(ChangeEventType.DEADLINE_EXTENSION);

    // 4. Human Verification Center: APPROVE grants OFFICIALLY_VERIFIED
    let currentRecordState: VerificationState = VerificationState.PENDING_REVIEW;
    const verificationTx = {
      verificationQueueItem: {
        update: jest.fn(async ({ data }) => ({ id: 'q-e2e', ...data })),
      },
      extractedRecord: {
        update: jest.fn(async ({ data }) => {
          currentRecordState = data.verificationState;
          return { id: 'ext-v1', verificationState: currentRecordState };
        }),
      },
      extractionEvidence: { updateMany: jest.fn(async () => ({ count: validated.evidence.length })) },
      contentRevision: {
        findFirst: jest.fn(async () => ({ revision: 1 })),
        create: jest.fn(async () => ({})),
      },
      sourceChangeEvent: { updateMany: jest.fn(async () => ({ count: 0 })) },
    };

    const verificationCenter = new VerificationCenterService(
      {
        verificationQueueItem: {
          findUnique: jest.fn(async () => ({
            id: 'q-e2e',
            entityType: 'EXTRACTED_RECORD',
            entityId: 'ext-v1',
            extractedRecordId: 'ext-v1',
            status: VerificationState.PENDING_REVIEW,
            reviewNotes: null,
            verifiedAt: null,
            extractedRecord: { id: 'ext-v1' },
          })),
        },
        $transaction: jest.fn(async (fn) => fn(verificationTx)),
      } as never,
      { record: jest.fn(async () => ({})) } as never,
    );

    const verified = await verificationCenter.reviewQueueItem(
      'q-e2e',
      { decision: 'APPROVE', reviewNotes: 'Verified against CGPSC PDF pages 1-2' },
      'verifier-1',
    );
    expect(verified.officialVerificationBadge).toBe('OFFICIALLY_VERIFIED');
    expect(currentRecordState).toBe(VerificationState.VERIFIED);

    // 5. Atomic Publishing Pipeline -> PostgreSQL + Typesense + Personalized FCM dispatch
    const searchUpsert = jest.fn(async () => ({}));
    const fcmDispatch = jest.fn(async () => ({ skipped: false }));
    const publishTx = {
      recruitmentCategory: { upsert: jest.fn(async () => ({ id: 'cat-psc', slug: 'state-psc' })) },
      recruitment: {
        findUnique: jest.fn(async () => null),
        create: jest.fn(async ({ data }) => ({ id: 'pub-cgpsc-1', ...data })),
      },
      state: { findMany: jest.fn(async () => [{ code: 'CG' }]) },
      recruitmentState: { deleteMany: jest.fn(), createMany: jest.fn() },
      recruitmentDate: { deleteMany: jest.fn(), createMany: jest.fn() },
      vacancyTotal: { deleteMany: jest.fn(), create: jest.fn() },
      ageRule: { deleteMany: jest.fn(), create: jest.fn() },
      ageRelaxation: { deleteMany: jest.fn(), createMany: jest.fn() },
      qualificationRule: { deleteMany: jest.fn(), create: jest.fn() },
      applicationFee: { deleteMany: jest.fn(), createMany: jest.fn() },
      selectionStage: { deleteMany: jest.fn(), createMany: jest.fn() },
      recruitmentDocument: { deleteMany: jest.fn(), createMany: jest.fn() },
      officialLink: { deleteMany: jest.fn(), createMany: jest.fn() },
      officialNotice: { create: jest.fn() },
      verificationLog: { create: jest.fn() },
      contentRevision: { create: jest.fn() },
      extractedRecord: { update: jest.fn() },
      verificationQueueItem: { updateMany: jest.fn() },
    };

    const publishingService = new PublishingService(
      {
        extractedRecord: {
          findUnique: jest.fn(async () => ({
            id: 'ext-v1',
            authorityCode: 'CGPSC',
            referenceNumber: validated.payload.notificationNumber,
            title: validated.payload.recruitmentTitle,
            sourceUrl: validated.payload.officialApplicationUrl,
            stateCodes: ['CG'],
            verificationState: currentRecordState,
            extractionStatus: ExtractionStatus.COMPLETED,
            document: {
              id: 'doc-1',
              fileName: 'cgpsc-sse-2026.pdf',
              originalUrl: 'https://psc.cg.gov.in/cgpsc-sse-2026.pdf',
              sha256Hash: scan.sha256Hash,
              downloadedAt: new Date('2026-07-01T00:00:00Z'),
            },
            evidence: [],
            structuredPayload: validated.payload,
          })),
        },
        recruitmentAuthority: {
          findUnique: jest.fn(async () => ({
            id: 'auth-cgpsc',
            code: 'CGPSC',
            name: 'Chhattisgarh Public Service Commission',
          })),
        },
        $transaction: jest.fn(async (fn) => fn(publishTx)),
      } as never,
      { record: jest.fn(async () => ({})) } as never,
      { upsertRecruitment: searchUpsert } as never,
      { dispatchVerifiedUpdate: fcmDispatch } as never,
    );

    const published = await publishingService.publishVerifiedExtractedRecord('ext-v1', 'verifier-1', {
      categorySlug: 'state-psc',
    });

    expect(published.published).toBe(true);
    expect(published.verificationState).toBe(VerificationState.PUBLISHED);
    expect(searchUpsert).toHaveBeenCalledWith(
      expect.objectContaining({ id: 'pub-cgpsc-1', authority_code: 'CGPSC', vacancy_count: 242 }),
    );
    expect(fcmDispatch).toHaveBeenCalledWith(
      expect.objectContaining({
        entityType: 'RECRUITMENT',
        entityId: 'pub-cgpsc-1',
        eventType: 'NEW_RECRUITMENT',
        authorityCode: 'CGPSC',
        stateCodes: ['CG'],
      }),
    );

    // 6. Personalized FCM preference matching confirms CG subscriber matches while TN subscriber is excluded
    const dispatchArg = (fcmDispatch.mock.calls[0] as unknown[])[0] as Parameters<
      typeof matchesUserPreferences
    >[1];
    expect(
      matchesUserPreferences(
        {
          notificationsEnabled: true,
          preferredStates: ['CG'],
          preferredAuthorities: ['CGPSC'],
          examInterests: [],
          newsAlertsEnabled: true,
          resultAlertsEnabled: true,
          deadlineAlertsEnabled: true,
        },
        dispatchArg,
      ),
    ).toBe(true);
    expect(
      matchesUserPreferences(
        {
          notificationsEnabled: true,
          preferredStates: ['TN'],
          preferredAuthorities: ['TNPSC'],
          examInterests: [],
          newsAlertsEnabled: true,
          resultAlertsEnabled: true,
          deadlineAlertsEnabled: true,
        },
        dispatchArg,
      ),
    ).toBe(false);
  });
});
