import { BadRequestException } from '@nestjs/common';
import { VerificationState } from '@prisma/client';
import { AdmitCardsService } from '../src/modules/admit-cards/admit-cards.module';
import { CalendarService } from '../src/modules/calendar/calendar.module';
import { ResultsService } from '../src/modules/results/results.module';

describe('Milestone 10: Independent Results, Admit Cards, Answer Keys, Cutoffs & Exam Schedules', () => {
  it('creates results and answer keys in PENDING_REVIEW, records audit logs, and transitions on verification', async () => {
    const auditRecord = jest.fn(async () => ({}));
    const revCreate = jest.fn(async () => ({}));

    const mockTx = {
      result: {
        update: jest.fn(async ({ data }) => ({ id: 'res-1', ...data })),
      },
      answerKey: {
        update: jest.fn(async ({ data }) => ({ id: 'ak-1', ...data })),
      },
      contentRevision: {
        findFirst: jest.fn(async () => null),
        create: revCreate,
      },
    };

    const mockPrisma = {
      recruitment: { findUnique: jest.fn(async () => ({ id: 'rec-1', title: 'SSC CGL 2026' })) },
      result: {
        create: jest.fn(async ({ data }) => ({ id: 'res-1', ...data })),
        findUnique: jest.fn(async () => ({
          id: 'res-1',
          verificationState: VerificationState.PENDING_REVIEW,
        })),
      },
      answerKey: {
        create: jest.fn(async ({ data }) => ({ id: 'ak-1', ...data })),
        findUnique: jest.fn(async () => ({
          id: 'ak-1',
          verificationState: VerificationState.PENDING_REVIEW,
        })),
      },
      cutoffRecord: {
        create: jest.fn(async ({ data }) => ({ id: 'cut-1', ...data })),
      },
      $transaction: jest.fn(async (fn) => fn(mockTx)),
    };

    const service = new ResultsService(mockPrisma as never, { record: auditRecord } as never);

    const draftRes = await service.createResult(
      {
        recruitmentId: 'rec-1',
        title: 'SSC CGL 2026 Tier-I Merit List & Result',
        officialUrl: 'https://ssc.gov.in/results/cgl-2026.pdf',
      },
      'admin-result-1',
    );
    expect(draftRes.verificationState).toBe(VerificationState.PENDING_REVIEW);

    const publishedRes = await service.verifyResult('res-1', VerificationState.PUBLISHED, 'admin-result-1');
    expect(publishedRes.verificationState).toBe(VerificationState.PUBLISHED);
    expect(revCreate).toHaveBeenCalled();

    const draftKey = await service.createAnswerKey(
      {
        recruitmentId: 'rec-1',
        title: 'SSC CGL 2026 Tier-I Provisional Answer Key',
        officialUrl: 'https://ssc.gov.in/answer-keys/cgl-2026.pdf',
      },
      'admin-result-1',
    );
    expect(draftKey.verificationState).toBe(VerificationState.PENDING_REVIEW);
    await service.verifyAnswerKey('ak-1', VerificationState.PUBLISHED, 'admin-result-1');

    // Rejects invalid cutoff > maxScore
    await expect(
      service.createCutoff(
        { recruitmentId: 'rec-1', categoryCode: 'UR', cutoffScore: 210, maxScore: 200, stageName: 'Tier-I' },
        'admin-result-1',
      ),
    ).rejects.toThrow(BadRequestException);

    const cutoff = await service.createCutoff(
      { recruitmentId: 'rec-1', categoryCode: 'obc', cutoffScore: 142.5, maxScore: 200, stageName: 'Tier-I' },
      'admin-result-1',
    );
    expect(cutoff.categoryCode).toBe('OBC');
    expect(auditRecord).toHaveBeenCalledTimes(5);
  });

  it('creates Admit Card releases in PENDING_REVIEW and supports verification publishing', async () => {
    const auditRecord = jest.fn(async () => ({}));
    const mockTx = {
      newsCategory: { upsert: jest.fn(async () => ({ id: 'cat-ac', slug: 'admit_card' })) },
      newsSource: {
        findFirst: jest.fn(async () => null),
        create: jest.fn(async ({ data }) => ({ id: 'ns-1', ...data })),
      },
      newsArticle: { create: jest.fn(async ({ data }) => ({ id: 'ac-1', ...data })) },
    };

    const mockPrisma = {
      newsArticle: {
        findUnique: jest.fn(async () => ({
          id: 'ac-1',
          verificationState: VerificationState.PENDING_REVIEW,
          revisionNumber: 1,
        })),
        update: jest.fn(async ({ data }) => ({ id: 'ac-1', ...data })),
      },
      $transaction: jest.fn(async (fn) => fn(mockTx)),
    };

    const service = new AdmitCardsService(mockPrisma as never, { record: auditRecord } as never);
    const created = await service.createAdmitCard(
      {
        title: 'RRB NTPC CBT-1 E-Admit Card Released',
        summary: 'Download hall ticket from regional RRB portal.',
        authorityName: 'RRB Bilaspur',
        officialUrl: 'https://rrbbilaspur.gov.in/admit-card',
        stateCode: 'CG',
      },
      'admin-1',
    );
    expect(created.verificationState).toBe(VerificationState.PENDING_REVIEW);

    const published = await service.verifyAdmitCard('ac-1', VerificationState.PUBLISHED, 'admin-1');
    expect(published.verificationState).toBe(VerificationState.PUBLISHED);
    expect(published.revisionNumber).toBe(2);
    expect(auditRecord).toHaveBeenCalledTimes(2);
  });

  it('creates counselling, document verification, and postponement schedule events with immutable revision history', async () => {
    const auditRecord = jest.fn(async () => ({}));
    const revCreate = jest.fn(async () => ({}));

    const mockTx = {
      examEvent: { update: jest.fn(async ({ data }) => ({ id: 'ev-1', ...data })) },
      contentRevision: {
        findFirst: jest.fn(async () => null),
        create: revCreate,
      },
    };

    const mockPrisma = {
      recruitment: { findUnique: jest.fn(async () => ({ id: 'rec-1' })) },
      examEvent: {
        create: jest.fn(async ({ data }) => ({ id: 'ev-1', ...data })),
        findUnique: jest.fn(async () => ({
          id: 'ev-1',
          title: 'CGPSC Document Verification Round 1',
          eventType: 'DOCUMENT_VERIFICATION',
          startsAt: new Date('2026-08-10T09:00:00Z'),
          endsAt: null,
          isCancelled: false,
        })),
      },
      $transaction: jest.fn(async (fn) => fn(mockTx)),
    };

    const service = new CalendarService(mockPrisma as never, { record: auditRecord } as never);
    const created = await service.createEvent(
      {
        recruitmentId: 'rec-1',
        eventType: 'DOCUMENT_VERIFICATION',
        title: 'CGPSC Document Verification Round 1',
        startsAtIso: '2026-08-10T09:00:00Z',
      },
      'admin-1',
    );
    expect(created.eventType).toBe('DOCUMENT_VERIFICATION');

    const postponed = await service.updateEventSchedule(
      'ev-1',
      {
        eventType: 'EXAM_POSTPONEMENT',
        startsAtIso: '2026-08-25T09:00:00Z',
      },
      'admin-1',
    );
    expect(postponed.eventType).toBe('EXAM_POSTPONEMENT');
    expect(revCreate).toHaveBeenCalled();
    expect(auditRecord).toHaveBeenCalledTimes(2);
  });
});
