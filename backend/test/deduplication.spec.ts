import { ChangeEventType, VerificationState } from '@prisma/client';
import {
  CandidateFingerprint,
  computeTitleSimilarity,
  detectStructuredChanges,
  matchCandidateAgainstExisting,
} from '../src/modules/deduplication/change-detector.engine';
import { DeduplicationService } from '../src/modules/deduplication/deduplication.service';

function makeCandidate(overrides: Partial<CandidateFingerprint> = {}): CandidateFingerprint {
  return {
    id: overrides.id ?? 'rec-new',
    entityType: 'EXTRACTED_RECORD',
    authorityCode: overrides.authorityCode ?? 'SSC',
    referenceNumber: overrides.referenceNumber !== undefined ? overrides.referenceNumber : 'SSC/CGL/2026/01',
    title: overrides.title ?? 'Combined Graduate Level Examination 2026',
    officialUrl: overrides.officialUrl ?? 'https://ssc.gov.in/portal/cgl-2026',
    pdfHash: overrides.pdfHash !== undefined ? overrides.pdfHash : 'sha-new',
    contentHash: overrides.contentHash ?? 'hash-new',
    publicationDate: overrides.publicationDate ?? '2026-06-15',
    structuredPayload: overrides.structuredPayload ?? {
      totalVacancies: 14582,
      applicationDeadline: '2026-07-14',
      minAgeYears: 18,
      maxAgeYears: 30,
      educationalQualification: "Bachelor's Degree",
    },
  };
}

describe('Milestone 7: Deduplication & Change Detection Engine', () => {
  it('suppresses exact duplicates matched by PDF hash or content hash', () => {
    const existing = makeCandidate({ id: 'rec-old', pdfHash: 'same-pdf-sha', contentHash: 'hash-1' });
    const incomingSamePdf = makeCandidate({ id: 'rec-2', pdfHash: 'same-pdf-sha', contentHash: 'hash-2' });
    const incomingSameContent = makeCandidate({ id: 'rec-3', pdfHash: 'other-pdf', contentHash: 'hash-1' });

    const pdfMatch = matchCandidateAgainstExisting(incomingSamePdf, [existing]);
    expect(pdfMatch.classification).toBe('EXACT_DUPLICATE');
    expect(pdfMatch.matchedBy).toBe('PDF_HASH');

    const contentMatch = matchCandidateAgainstExisting(incomingSameContent, [existing]);
    expect(contentMatch.classification).toBe('EXACT_DUPLICATE');
    expect(contentMatch.matchedBy).toBe('CONTENT_HASH');
  });

  it('matches revisions by advertisement number, URL, or high title similarity within same authority', () => {
    const existing = makeCandidate({ id: 'rec-orig', pdfHash: 'sha-1', contentHash: 'hash-1' });

    // Match via reference number even when URL and hash changed
    const corrigendumByRef = makeCandidate({
      id: 'rec-corr',
      referenceNumber: 'SSC-CGL-2026-01', // normalized match
      officialUrl: 'https://ssc.gov.in/portal/corrigendum-1',
      pdfHash: 'sha-2',
      contentHash: 'hash-2',
    });
    const refMatch = matchCandidateAgainstExisting(corrigendumByRef, [existing]);
    expect(refMatch.classification).toBe('REVISION_MATCH');
    expect(refMatch.matchedBy).toBe('REFERENCE_NUMBER');

    // Match via title similarity when reference number is absent
    const extensionByTitle = makeCandidate({
      id: 'rec-ext',
      referenceNumber: null,
      title: 'Combined Graduate Level Examination 2026 Corrigendum',
      officialUrl: 'https://ssc.gov.in/portal/notice-ext',
      pdfHash: 'sha-3',
      contentHash: 'hash-3',
    });
    expect(computeTitleSimilarity(extensionByTitle.title, existing.title)).toBeGreaterThanOrEqual(0.72);
    const titleMatch = matchCandidateAgainstExisting(extensionByTitle, [existing]);
    expect(titleMatch.classification).toBe('REVISION_MATCH');
    expect(titleMatch.matchedBy).toBe('TITLE_SIMILARITY');
  });

  it('detects all 10 required ChangeEventTypes accurately including multi-change corrigendums', () => {
    const base = makeCandidate({
      id: 'rec-orig',
      contentHash: 'hash-1',
      structuredPayload: {
        totalVacancies: 500,
        applicationDeadline: '2026-07-15',
        minAgeYears: 18,
        maxAgeYears: 30,
        educationalQualification: 'Graduate',
        salaryPayScale: 'Level-6',
      },
    });

    // 1. NEW_NOTIFICATION
    const brandNew = detectStructuredChanges(
      makeCandidate({ title: 'CGPSC State Service Exam 2026', referenceNumber: 'CGPSC/2026/01' }),
      null,
    );
    expect(brandNew.map((c) => c.changeType)).toContain(ChangeEventType.NEW_NOTIFICATION);

    // 2, 3, 4. Combined DEADLINE_EXTENSION + VACANCY_CHANGE + ELIGIBILITY_CHANGE
    const multiUpdate = detectStructuredChanges(
      makeCandidate({
        contentHash: 'hash-2',
        title: 'Corrigendum - Combined Graduate Level Examination 2026',
        structuredPayload: {
          totalVacancies: 650,
          applicationDeadline: '2026-07-31',
          minAgeYears: 18,
          maxAgeYears: 32,
          educationalQualification: 'Graduate',
          salaryPayScale: 'Level-7',
        },
      }),
      base,
    );
    const multiTypes = multiUpdate.map((c) => c.changeType);
    expect(multiTypes).toEqual(
      expect.arrayContaining([
        ChangeEventType.DEADLINE_EXTENSION,
        ChangeEventType.VACANCY_CHANGE,
        ChangeEventType.ELIGIBILITY_CHANGE,
        ChangeEventType.CORRECTED_NOTIFICATION,
      ]),
    );

    // 5. EXAM_POSTPONEMENT
    expect(
      detectStructuredChanges(
        makeCandidate({ title: 'Notice regarding postponement of Tier-I CBT Exam 2026' }),
        base,
      ).map((c) => c.changeType),
    ).toContain(ChangeEventType.EXAM_POSTPONEMENT);

    // 6. RECRUITMENT_CANCELLATION
    expect(
      detectStructuredChanges(
        makeCandidate({ title: 'Official Notice: Cancellation of Recruitment Advt 01/2026' }),
        base,
      ).map((c) => c.changeType),
    ).toContain(ChangeEventType.RECRUITMENT_CANCELLATION);

    // 7. NEW_ADMIT_CARD
    expect(
      detectStructuredChanges(
        makeCandidate({ title: 'Download E-Admit Card for RRB NTPC CBT-1 2026' }),
        null,
      ).map((c) => c.changeType),
    ).toContain(ChangeEventType.NEW_ADMIT_CARD);

    // 8. NEW_ANSWER_KEY
    expect(
      detectStructuredChanges(
        makeCandidate({ title: 'Provisional Answer Key and Objection Tracker for SSC CGL 2026' }),
        null,
      ).map((c) => c.changeType),
    ).toContain(ChangeEventType.NEW_ANSWER_KEY);

    // 9. NEW_RESULT
    expect(
      detectStructuredChanges(
        makeCandidate({ title: 'Final Result and Cutoff Marks for UPSC CDS 2026' }),
        null,
      ).map((c) => c.changeType),
    ).toContain(ChangeEventType.NEW_RESULT);

    // 10. Standalone CORRECTED_NOTIFICATION
    expect(
      detectStructuredChanges(
        makeCandidate({ title: 'Addendum / Corrigendum to State Police Recruitment Notice' }),
        null,
      ).map((c) => c.changeType),
    ).toContain(ChangeEventType.CORRECTED_NOTIFICATION);
  });

  it('creates immutable ContentRevision, SourceChangeEvent, VerificationQueueItem, and AdminAlert without overwriting original records', async () => {
    const revisionCreate = jest.fn(async ({ data }) => ({ id: 'rev-2', ...data }));
    const eventCreate = jest.fn(async ({ data }) => ({ id: `evt-${data.changeType}`, ...data }));
    const queueUpsert = jest.fn(async ({ create }) => ({ id: 'q-1', ...create }));
    const alertCreate = jest.fn(async ({ data }) => ({ id: 'alert-1', ...data }));
    const sourceUpdate = jest.fn(async () => ({}));

    const mockTx = {
      contentRevision: {
        findFirst: jest.fn(async () => ({ revision: 1 })),
        create: revisionCreate,
      },
      sourceChangeEvent: { create: eventCreate },
      verificationQueueItem: { upsert: queueUpsert },
      adminAlert: { create: alertCreate },
      source: { update: sourceUpdate },
    };

    const mockPrisma = {
      extractedRecord: {
        findUnique: jest.fn(async () => ({
          id: 'rec-postpone',
          sourceId: 'src-ssc',
          authorityCode: 'SSC',
          referenceNumber: 'SSC/CGL/2026/01',
          title: 'Important Notice: Exam Postponement and Deadline Extended for SSC CGL 2026',
          sourceUrl: 'https://ssc.gov.in/notice-postpone.pdf',
          contentHash: 'hash-v2',
          createdAt: new Date('2026-06-20T00:00:00Z'),
          document: { sha256Hash: 'pdf-sha-v2' },
          structuredPayload: {
            totalVacancies: 14582,
            applicationDeadline: '2026-07-30',
          },
        })),
        findMany: jest.fn(async () => [
          {
            id: 'rec-original',
            sourceId: 'src-ssc',
            authorityCode: 'SSC',
            referenceNumber: 'SSC/CGL/2026/01',
            title: 'Combined Graduate Level Examination 2026',
            sourceUrl: 'https://ssc.gov.in/notice-v1.pdf',
            contentHash: 'hash-v1',
            createdAt: new Date('2026-06-15T00:00:00Z'),
            document: { sha256Hash: 'pdf-sha-v1' },
            structuredPayload: {
              totalVacancies: 14582,
              applicationDeadline: '2026-07-14',
            },
          },
        ]),
        update: jest.fn(), // Must NOT be called (original record never overwritten)
      },
      $transaction: jest.fn(async (fn) => fn(mockTx)),
    };

    const service = new DeduplicationService(mockPrisma as never, { record: jest.fn() } as never);
    const result = await service.evaluateExtractedRecord('rec-postpone', 'admin-1');

    expect(result.classification).toBe('REVISION_MATCH');
    expect(result.matchedEntityId).toBe('rec-original');
    expect(result.revisionNumber).toBe(2);
    expect(mockPrisma.extractedRecord.update).not.toHaveBeenCalled();

    // Immutable ContentRevision created at revision 2 linked to original entity
    expect(revisionCreate).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({
          entityType: 'EXTRACTED_RECORD',
          entityId: 'rec-original',
          revision: 2,
        }),
      }),
    );

    // Both EXAM_POSTPONEMENT and DEADLINE_EXTENSION emitted and queued for verification
    const emittedTypes = result.changeEvents.map((e) => e.changeType);
    expect(emittedTypes).toEqual(
      expect.arrayContaining([ChangeEventType.EXAM_POSTPONEMENT, ChangeEventType.DEADLINE_EXTENSION]),
    );
    expect(queueUpsert).toHaveBeenCalledWith(
      expect.objectContaining({
        create: expect.objectContaining({
          entityType: 'CHANGE_EVENT',
          status: VerificationState.PENDING_REVIEW,
        }),
      }),
    );

    // High-impact alert emitted for EXAM_POSTPONEMENT
    expect(alertCreate).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({ category: 'HIGH_IMPACT_CHANGE', severity: 'WARNING' }),
      }),
    );
    expect(sourceUpdate).toHaveBeenCalled();
  });
});
