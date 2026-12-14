import { BadRequestException } from '@nestjs/common';
import { VerificationState } from '@prisma/client';
import { VerificationCenterService } from '../src/modules/verification/verification-center.service';

describe('Milestone 8: Human Verification Center Service', () => {
  it('returns complete side-by-side dossier with PDF evidence, revisions, and unverified badge before approval', async () => {
    const mockPrisma = {
      verificationQueueItem: {
        findUnique: jest.fn(async () => ({
          id: 'q-1',
          entityType: 'EXTRACTED_RECORD',
          entityId: 'rec-1',
          extractedRecordId: 'rec-1',
          priority: 65,
          status: VerificationState.PENDING_REVIEW,
          assignedAdminId: null,
          reviewerAdminId: null,
          reviewNotes: null,
          verifiedAt: null,
          createdAt: new Date('2026-06-15T10:00:00Z'),
          updatedAt: new Date('2026-06-15T10:00:00Z'),
          extractedRecord: {
            id: 'rec-1',
            title: 'SSC CGL 2026',
            authorityCode: 'SSC',
            missingFields: ['ageCutoffDate'],
            structuredPayload: { totalVacancies: 14582 },
            document: {
              id: 'doc-1',
              fileName: 'ssc-cgl-2026.pdf',
              originalUrl: 'https://ssc.gov.in/notice.pdf',
              mimeType: 'application/pdf',
              pageCount: 12,
              usedOcr: false,
              detectedLanguage: 'en',
              safetyScanPassed: true,
              storageUri: '/tmp/ssc.pdf',
              extractedText: '--- PAGE 1 ---\nTotal Vacancies: 14582',
            },
            evidence: [
              {
                id: 'ev-1',
                fieldName: 'totalVacancies',
                originalValue: '14582',
                correctedValue: null,
                pageNumber: 1,
                supportingText: 'Total Vacancies: 14582',
                extractionMethod: 'PDF_TEXT',
                confidenceScore: 0.9,
                verificationState: VerificationState.PENDING_REVIEW,
              },
            ],
          },
        })),
      },
      contentRevision: {
        findMany: jest.fn(async () => [{ id: 'rev-1', revision: 1, diffJson: {} }]),
      },
      sourceChangeEvent: {
        findMany: jest.fn(async () => [{ id: 'evt-1', changeType: 'NEW_NOTIFICATION' }]),
      },
    };

    const service = new VerificationCenterService(mockPrisma as never, { record: jest.fn() } as never);
    const dossier = await service.getVerificationDossier('q-1');

    expect(dossier.officialVerificationBadge).toBe('UNVERIFIED_PENDING_HUMAN_REVIEW');
    expect(dossier.sourceDocument?.fileName).toBe('ssc-cgl-2026.pdf');
    expect(dossier.evidence).toHaveLength(1);
    expect(dossier.evidence[0].pageNumber).toBe(1);
    expect(dossier.revisions).toHaveLength(1);
    expect(dossier.changeEvents).toHaveLength(1);
  });

  it('corrects an inaccurate field while preserving originalValue, clearing missingFields, and recording revision + audit log', async () => {
    let updatedEvidenceArgs: Record<string, unknown> | null = null;
    let updatedRecordArgs: Record<string, unknown> | null = null;
    const revCreate = jest.fn(async ({ data }) => data);
    const auditRecord = jest.fn(async () => ({}));

    const mockTx = {
      extractionEvidence: {
        update: jest.fn(async (args) => {
          updatedEvidenceArgs = args.data;
          return { id: 'ev-1', originalValue: '14580', ...args.data };
        }),
      },
      extractedRecord: {
        update: jest.fn(async (args) => {
          updatedRecordArgs = args.data;
          return { id: 'rec-1', ...args.data };
        }),
      },
      contentRevision: {
        findFirst: jest.fn(async () => ({ revision: 1 })),
        create: revCreate,
      },
    };

    const mockPrisma = {
      extractionEvidence: {
        findUnique: jest.fn(async () => ({
          id: 'ev-1',
          extractedRecordId: 'rec-1',
          fieldName: 'totalVacancies',
          originalValue: '14580',
          extractedRecord: {
            id: 'rec-1',
            structuredPayload: { totalVacancies: 14580 },
            missingFields: ['totalVacancies', 'ageCutoffDate'],
          },
        })),
      },
      $transaction: jest.fn(async (fn) => fn(mockTx)),
    };

    const service = new VerificationCenterService(mockPrisma as never, { record: auditRecord } as never);
    await service.correctEvidenceField('ev-1', { correctedValue: '14,582', note: 'Verified from page 1 table' }, 'admin-verif-1');

    // Original extracted value MUST NOT be overwritten
    expect(updatedEvidenceArgs?.['originalValue']).toBeUndefined();
    expect(updatedEvidenceArgs?.['correctedValue']).toBe('14,582');
    expect(updatedEvidenceArgs?.['verificationState']).toBe(VerificationState.VERIFIED);

    // Coerced integer merged into structuredPayload & removed from missingFields
    const payload = (updatedRecordArgs as Record<string, unknown> | null)?.[
      'structuredPayload'
    ] as Record<string, unknown> | undefined;
    expect(payload?.totalVacancies).toBe(14582);
    expect((updatedRecordArgs as Record<string, unknown> | null)?.['missingFields']).toEqual([
      'ageCutoffDate',
    ]);

    expect(revCreate).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({
          entityType: 'EXTRACTED_RECORD',
          entityId: 'rec-1',
          revision: 2,
          createdBy: 'admin-verif-1',
        }),
      }),
    );
    expect(auditRecord).toHaveBeenCalledWith(
      expect.objectContaining({ action: 'EVIDENCE_FIELD_CORRECTED', adminId: 'admin-verif-1' }),
    );
  });

  it('grants OFFICIALLY_VERIFIED only on APPROVE with reviewerId & timestamp, and requires notes on REQUEST_CORRECTION', async () => {
    const queueUpdate = jest.fn(async ({ data }) => ({ id: 'q-1', ...data }));
    const recordUpdate = jest.fn(async ({ data }) => ({ id: 'rec-1', ...data }));
    const evidenceUpdateMany = jest.fn(async () => ({ count: 4 }));
    const revCreate = jest.fn(async () => ({}));
    const auditRecord = jest.fn(async () => ({}));

    const mockTx = {
      verificationQueueItem: { update: queueUpdate },
      extractedRecord: { update: recordUpdate },
      extractionEvidence: { updateMany: evidenceUpdateMany },
      contentRevision: {
        findFirst: jest.fn(async () => ({ revision: 2 })),
        create: revCreate,
      },
      sourceChangeEvent: { updateMany: jest.fn(async () => ({ count: 0 })) },
    };

    const mockPrisma = {
      verificationQueueItem: {
        findUnique: jest.fn(async () => ({
          id: 'q-1',
          entityType: 'EXTRACTED_RECORD',
          entityId: 'rec-1',
          extractedRecordId: 'rec-1',
          status: VerificationState.PENDING_REVIEW,
          reviewNotes: null,
          verifiedAt: null,
          extractedRecord: { id: 'rec-1' },
        })),
      },
      $transaction: jest.fn(async (fn) => fn(mockTx)),
    };

    const service = new VerificationCenterService(mockPrisma as never, { record: auditRecord } as never);

    // REQUEST_CORRECTION without reviewNotes MUST throw
    await expect(
      service.reviewQueueItem('q-1', { decision: 'REQUEST_CORRECTION' }, 'admin-verif-1'),
    ).rejects.toThrow(BadRequestException);

    // APPROVE grants VERIFIED + OFFICIALLY_VERIFIED + reviewerAdminId + verifiedAt
    const approved = await service.reviewQueueItem(
      'q-1',
      { decision: 'APPROVE', reviewNotes: 'Cross-checked against SSC official PDF' },
      'admin-verif-1',
    );

    expect(approved.status).toBe(VerificationState.VERIFIED);
    expect(approved.officialVerificationBadge).toBe('OFFICIALLY_VERIFIED');
    expect(approved.reviewerAdminId).toBe('admin-verif-1');
    expect(approved.verifiedAt).toBeInstanceOf(Date);
    expect(recordUpdate).toHaveBeenCalledWith(
      expect.objectContaining({ data: { verificationState: VerificationState.VERIFIED } }),
    );
    expect(auditRecord).toHaveBeenCalledWith(
      expect.objectContaining({
        action: 'VERIFICATION_APPROVED_OFFICIALLY_VERIFIED',
        adminId: 'admin-verif-1',
      }),
    );
  });
});
