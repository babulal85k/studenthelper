import { BadRequestException } from '@nestjs/common';
import { ExtractionStatus, VerificationState } from '@prisma/client';
import * as fs from 'fs';
import * as os from 'os';
import * as path from 'path';
import { validateAndSanitizeExtraction } from '../src/modules/ai-extraction/ai-extraction.schema';
import {
  AiExtractionService,
  extractDeterministicRecruitment,
  parseIndianDateToIso,
  splitExtractedPages,
} from '../src/modules/ai-extraction/ai-extraction.service';
import { ConditionalOcrService } from '../src/modules/ai-extraction/ocr.provider';

const SAMPLE_MULTIPAGE_NOTIFICATION = `--- PAGE 1 ---
STAFF SELECTION COMMISSION
Advertisement No: SSC/CGL/2026/01
Name of Examination: Combined Graduate Level Examination 2026
Department: Staff Selection Commission (DoPT)
Total Vacancies: 14,582
Category breakdown: UR: 6200, OBC: 3900, SC: 2180, ST: 1090, EWS: 1212
Starting Date of Online Application: 15/06/2026
Last Date for submission of online applications: 14 July 2026
Official Website: https://ssc.gov.in/portal/apply

--- PAGE 2 ---
Age Limit: 18 to 30 years
Age Cutoff Date: 01-08-2026
Age Relaxation: SC/ST 5 years relaxation, OBC 3 years relaxation, PwBD 10 years relaxation.
Essential Educational Qualification: Bachelor's Degree from a recognized University.
Required Subjects: Any Graduate Discipline (Statistics for JSO)
Application Fee: General/OBC Rs. 100. SC/ST/Female exempted (Nil).

--- PAGE 3 ---
Selection Procedure: Tier-I Preliminary Examination followed by Tier-II Main Examination, Skill Test, and Document Verification.
Pay Scale: Level-7 (Rs. 44,900 to Rs. 1,42,400)
Passport size photograph requirements: 200x230 px, 20 KB to 50 KB in JPEG format with white background.
Signature requirements: 140x60 px, 10 KB to 20 KB in JPEG format with black ink on white paper.
`;

describe('Milestone 6: Conditional OCR & AI Structured Extraction Engine', () => {
  const prevOcrProvider = process.env.OCR_PROVIDER;
  const prevVisionKey = process.env.GOOGLE_VISION_API_KEY;

  afterEach(() => {
    process.env.OCR_PROVIDER = prevOcrProvider;
    process.env.GOOGLE_VISION_API_KEY = prevVisionKey;
  });

  it('extracts all 18 structured fields with accurate PDF page numbers and supporting quotes', () => {
    const pages = splitExtractedPages(SAMPLE_MULTIPAGE_NOTIFICATION);
    expect(pages).toHaveLength(3);

    const { raw, evidence } = extractDeterministicRecruitment(pages, 'PDF_TEXT');
    const validated = validateAndSanitizeExtraction(raw, evidence, SAMPLE_MULTIPAGE_NOTIFICATION);

    expect(validated.payload.notificationNumber).toBe('SSC/CGL/2026/01');
    expect(validated.payload.recruitmentTitle).toContain('Combined Graduate Level Examination 2026');
    expect(validated.payload.department).toContain('Staff Selection Commission');
    expect(validated.payload.totalVacancies).toBe(14582);
    expect(validated.payload.categoryWiseVacancies.length).toBeGreaterThanOrEqual(5);
    expect(validated.payload.applicationStartDate).toBe('2026-06-15');
    expect(validated.payload.applicationDeadline).toBe('2026-07-14');
    expect(validated.payload.minAgeYears).toBe(18);
    expect(validated.payload.maxAgeYears).toBe(30);
    expect(validated.payload.ageCutoffDate).toBe('2026-08-01');
    expect(validated.payload.categoryRelaxations).toEqual(
      expect.arrayContaining([
        { categoryCode: 'SC', relaxationYears: 5 },
        { categoryCode: 'ST', relaxationYears: 5 },
        { categoryCode: 'OBC', relaxationYears: 3 },
      ]),
    );
    expect(validated.payload.educationalQualification).toContain("Bachelor's Degree");
    expect(validated.payload.requiredSubjects).toContain('Any Graduate Discipline');
    expect(validated.payload.applicationFees).toEqual(
      expect.arrayContaining([{ categoryLabel: 'General/OBC', amountInr: 100 }]),
    );
    expect(validated.payload.selectionStages).toEqual(
      expect.arrayContaining(['Preliminary Examination', 'Main Examination', 'Document Verification']),
    );
    expect(validated.payload.salaryPayScale).toContain('Level-7');
    expect(validated.payload.photoRequirements).toMatchObject({
      widthPx: 200,
      heightPx: 230,
      minSizeKb: 20,
      maxSizeKb: 50,
    });
    expect(validated.payload.signatureRequirements).toMatchObject({
      widthPx: 140,
      heightPx: 60,
      minSizeKb: 10,
      maxSizeKb: 20,
    });
    expect(validated.payload.officialApplicationUrl).toBe('https://ssc.gov.in/portal/apply');
    expect(validated.missingFields).toHaveLength(0);

    // Verify page-level provenance across pages 1, 2, and 3
    const notifEv = validated.evidence.find((e) => e.fieldName === 'notificationNumber');
    const ageEv = validated.evidence.find((e) => e.fieldName === 'ageCutoffDate');
    const photoEv = validated.evidence.find((e) => e.fieldName === 'photoRequirements');
    expect(notifEv?.pageNumber).toBe(1);
    expect(ageEv?.pageNumber).toBe(2);
    expect(photoEv?.pageNumber).toBe(3);
  });

  it('parses Hindi/regional official notification fields without fabricating missing fields', () => {
    const hindiText = `--- PAGE 1 ---
विज्ञापन क्रमांक: CGVYAPAM/2026/09
भर्ती परीक्षा: छत्तीसगढ़ पटवारी भर्ती परीक्षा 2026
विभाग: राजस्व एवं आपदा प्रबंधन विभाग
कुल पद: 350
आवेदन प्रारंभ तिथि: 01.07.2026
अंतिम तिथि: 31.07.2026
आयु सीमा: 18 से 40 वर्ष
शैक्षणिक योग्यता: 12वीं उत्तीर्ण एवं कंप्यूटर डिप्लोमा
वेतनमान: Level-6 Rs. 25300-80500
`;
    const pages = splitExtractedPages(hindiText);
    const { raw, evidence } = extractDeterministicRecruitment(pages, 'PDF_TEXT');
    const validated = validateAndSanitizeExtraction(raw, evidence, hindiText);

    expect(validated.payload.notificationNumber).toBe('CGVYAPAM/2026/09');
    expect(validated.payload.totalVacancies).toBe(350);
    expect(validated.payload.applicationStartDate).toBe('2026-07-01');
    expect(validated.payload.applicationDeadline).toBe('2026-07-31');
    expect(validated.payload.minAgeYears).toBe(18);
    expect(validated.payload.maxAgeYears).toBe(40);
    // Absent fields MUST remain null and appear in missingFields[]
    expect(validated.payload.ageCutoffDate).toBeNull();
    expect(validated.payload.officialApplicationUrl).toBeNull();
    expect(validated.missingFields).toEqual(
      expect.arrayContaining(['ageCutoffDate', 'officialApplicationUrl']),
    );
  });

  it('strips ungrounded hallucinated AI claims to null and flags them in missingFields[]', () => {
    const minimalText = '--- PAGE 1 ---\nShort Official Notice: SSC Examination Update.';
    const validated = validateAndSanitizeExtraction(
      {
        recruitmentTitle: 'SSC Examination Update',
        totalVacancies: 9999, // Hallucinated number not present in document
        applicationDeadline: '2026-12-31', // Hallucinated date
        officialApplicationUrl: 'http://insecure.example.com/fake', // Non-HTTPS
      },
      [
        {
          fieldName: 'totalVacancies',
          originalValue: '9999',
          pageNumber: 1,
          supportingText: 'Total 9999 vacancies announced today',
          extractionMethod: 'AI_STRUCTURED',
          confidenceScore: 0.95,
        },
        {
          fieldName: 'applicationDeadline',
          originalValue: '2026-12-31',
          pageNumber: 1,
          supportingText: 'Apply by 2026-12-31',
          extractionMethod: 'AI_STRUCTURED',
          confidenceScore: 0.9,
        },
      ],
      minimalText,
    );

    expect(validated.payload.totalVacancies).toBeNull();
    expect(validated.payload.applicationDeadline).toBeNull();
    expect(validated.payload.officialApplicationUrl).toBeNull();
    expect(validated.validationWarnings.length).toBeGreaterThanOrEqual(2);
    expect(validated.missingFields).toEqual(
      expect.arrayContaining(['totalVacancies', 'applicationDeadline', 'officialApplicationUrl']),
    );
  });

  it('saves ExtractedRecord as EXTRACTED and queues PENDING_REVIEW (never VERIFIED or PUBLISHED)', async () => {
    let createdRecordData: Record<string, unknown> | null = null;
    let createdEvidenceCount = 0;
    let queuedStatus: string | null = null;

    const mockTx = {
      extractedRecord: {
        create: jest.fn(async ({ data }) => {
          createdRecordData = data;
          return { id: 'rec-1', ...data };
        }),
      },
      extractionEvidence: {
        createMany: jest.fn(async ({ data }) => {
          createdEvidenceCount = data.length;
          return { count: data.length };
        }),
      },
      verificationQueueItem: {
        upsert: jest.fn(async ({ create }) => {
          queuedStatus = create.status;
          return { id: 'q-1', ...create };
        }),
      },
    };

    const mockPrisma = {
      sourceDocument: {
        findUnique: jest.fn(async () => ({
          id: 'doc-1',
          sourceId: 'src-1',
          fileName: 'ssc-cgl-2026.pdf',
          originalUrl: 'https://ssc.gov.in/notice.pdf',
          sha256Hash: 'abc123',
          extractionStatus: ExtractionStatus.COMPLETED,
          usedOcr: false,
          extractedText: SAMPLE_MULTIPAGE_NOTIFICATION,
          source: {
            stateCode: 'IN',
            authority: { code: 'SSC', name: 'Staff Selection Commission' },
          },
        })),
      },
      extractedRecord: {
        findUnique: jest.fn(async () => ({
          id: 'rec-1',
          verificationState: VerificationState.EXTRACTED,
          evidence: [],
          verificationItems: [],
        })),
      },
      $transaction: jest.fn(async (fn) => fn(mockTx)),
    };

    const mockAudit = { record: jest.fn(async () => ({})) };
    const service = new AiExtractionService(
      mockPrisma as never,
      new ConditionalOcrService(),
      mockAudit as never,
    );

    await service.extractFromDocument('doc-1', 'admin-1', { forceDeterministic: true });

    expect(createdRecordData?.['verificationState']).toBe(VerificationState.EXTRACTED);
    expect(createdRecordData?.['verificationState']).not.toBe(VerificationState.VERIFIED);
    expect(createdRecordData?.['verificationState']).not.toBe(VerificationState.PUBLISHED);
    expect(createdEvidenceCount).toBeGreaterThanOrEqual(10);
    expect(queuedStatus).toBe(VerificationState.PENDING_REVIEW);
    expect(mockAudit.record).toHaveBeenCalledWith(
      expect.objectContaining({ action: 'AI_EXTRACTION_COMPLETED', entityId: 'rec-1' }),
    );
  });

  it('skips unnecessary OCR on native-text PDFs and fails honestly when OCR provider is unconfigured', async () => {
    delete process.env.OCR_PROVIDER;
    delete process.env.GOOGLE_VISION_API_KEY;

    const tmpFile = path.join(os.tmpdir(), `ocr-test-${Date.now()}.png`);
    fs.writeFileSync(tmpFile, Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]));

    const alertCreate = jest.fn(async () => ({}));
    const docUpdate = jest.fn(async () => ({}));

    const mockPrisma = {
      sourceDocument: {
        findUnique: jest
          .fn()
          .mockResolvedValueOnce({
            id: 'native-doc',
            sourceId: 'src-1',
            fileName: 'native.pdf',
            mimeType: 'application/pdf',
            storageUri: tmpFile,
            extractionStatus: ExtractionStatus.COMPLETED,
            usedOcr: false,
            extractedText: 'A'.repeat(150),
          })
          .mockResolvedValueOnce({
            id: 'scanned-doc',
            sourceId: 'src-1',
            fileName: 'scanned.png',
            mimeType: 'image/png',
            storageUri: tmpFile,
            extractionStatus: ExtractionStatus.NEEDS_OCR,
            usedOcr: false,
            extractedText: null,
          }),
        update: docUpdate,
      },
      adminAlert: { create: alertCreate },
    };

    const service = new AiExtractionService(
      mockPrisma as never,
      new ConditionalOcrService(),
      { record: jest.fn() } as never,
    );

    const skippedRes = await service.runConditionalOcr('native-doc', 'admin-1');
    expect(skippedRes.skipped).toBe(true);
    expect(skippedRes.reason).toBe('NATIVE_TEXT_ALREADY_EXTRACTED');

    await expect(service.runConditionalOcr('scanned-doc', 'admin-1')).rejects.toThrow(
      BadRequestException,
    );
    expect(alertCreate).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({ category: 'OCR_FAILURE', severity: 'ERROR' }),
      }),
    );

    fs.unlinkSync(tmpFile);
  });

  it('parses valid Indian dates strictly and produces short attributed news summaries', () => {
    expect(parseIndianDateToIso('15/06/2026')).toBe('2026-06-15');
    expect(parseIndianDateToIso('31st December, 2026')).toBe('2026-12-31');
    expect(parseIndianDateToIso('31/02/2026')).toBeNull(); // Impossible calendar date

    const service = new AiExtractionService({} as never, new ConditionalOcrService(), {} as never);
    const summary = service.generateShortNewsSummary(
      'UPSC Civil Services Preliminary Exam Schedule Announced',
      'The Union Public Service Commission released the official preliminary exam timetable for 2026. '.repeat(6),
      'Press Information Bureau',
    );
    expect(summary.length).toBeLessThanOrEqual(260);
    expect(summary).toContain('Source: Press Information Bureau');
  });
});
