import { BadRequestException } from '@nestjs/common';
import { CalendarService } from '../src/modules/calendar/calendar.module';
import { NewsService } from '../src/modules/news/news.module';
import { NotificationsService } from '../src/modules/notifications/notifications.module';
import { ResultsService } from '../src/modules/results/results.module';

describe('News, Results, Calendar & Notifications Services', () => {
  it('NewsService queries only VERIFIED/PUBLISHED notices and retains provenance metadata', async () => {
    const prismaMock = {
      newsArticle: {
        findMany: jest.fn().mockResolvedValue([
          {
            id: 'n1',
            title: 'SSC CGL Admit Card Released',
            summary: 'Regional links active',
            sourceUrl: 'https://ssc.gov.in/admit-card',
            stateCode: 'IN',
            publishedAt: new Date('2026-12-10T06:00:00Z'),
            retrievedAt: new Date('2026-12-10T06:15:00Z'),
            verificationState: 'PUBLISHED',
            revisionNumber: 2,
            category: { slug: 'admit_card' },
            source: { name: 'Staff Selection Commission' },
          },
        ]),
        count: jest.fn().mockResolvedValue(1),
      },
    };

    const service = new NewsService(prismaMock as never);
    const res = await service.listNotices({ type: 'admit_card', state: 'CG' });

    expect(prismaMock.newsArticle.findMany).toHaveBeenCalledWith(
      expect.objectContaining({
        where: expect.objectContaining({
          verificationState: { in: ['VERIFIED', 'PUBLISHED'] },
          stateCode: { in: ['IN', 'CG'] },
        }),
      }),
    );
    expect(res.items[0]).toMatchObject({
      type: 'ADMIT_CARD',
      authorityName: 'Staff Selection Commission',
      sourceUrl: 'https://ssc.gov.in/admit-card',
      revisionNumber: 2,
    });
  });

  it('ResultsService returns verified results, answer keys, and cutoffs', async () => {
    const prismaMock = {
      result: {
        findMany: jest.fn().mockResolvedValue([]),
        count: jest.fn().mockResolvedValue(0),
      },
      answerKey: {
        findMany: jest.fn().mockResolvedValue([]),
        count: jest.fn().mockResolvedValue(0),
      },
      cutoffRecord: {
        findMany: jest.fn().mockResolvedValue([
          {
            id: 'cut-1',
            recruitmentId: 'rec-1',
            categoryCode: 'OBC_NCL',
            cutoffScore: 142.5,
            maxScore: 200,
            stageName: 'Tier-I',
            recruitment: { title: 'SSC CGL', authority: { code: 'SSC' } },
          },
        ]),
      },
    };

    const service = new ResultsService(prismaMock as never);
    const cutoffs = await service.listCutoffs('rec-1');
    expect(cutoffs).toHaveLength(1);
    expect(cutoffs[0].cutoffScore).toBe(142.5);
  });

  it('CalendarService excludes cancelled events by default and returns revisionNumber', async () => {
    const prismaMock = {
      examEvent: {
        findMany: jest.fn().mockResolvedValue([
          {
            id: 'ev-1',
            recruitmentId: 'rec-1',
            eventType: 'EXAM_DATE',
            title: 'Prelims CBT',
            startsAt: new Date('2027-02-15T04:30:00Z'),
            endsAt: null,
            isCancelled: false,
            recruitment: {
              title: 'CGPSC State Service',
              revisionNumber: 3,
              authority: { code: 'CGPSC', name: 'Chhattisgarh PSC' },
              officialLinks: [{ linkType: 'NOTIFICATION', url: 'https://psc.cg.gov.in/notice.pdf' }],
            },
          },
        ]),
      },
    };

    const service = new CalendarService(prismaMock as never);
    const res = await service.listEvents({});
    expect(res.items[0].revisionNumber).toBe(3);
    expect(prismaMock.examEvent.findMany).toHaveBeenCalledWith(
      expect.objectContaining({
        where: expect.objectContaining({ isCancelled: false }),
      }),
    );
  });

  it('NotificationsService deduplicates reminders, validates FCM token, and cancels on recruitment cancellation', async () => {
    const prismaMock = {
      user: { upsert: jest.fn().mockResolvedValue({ id: 'u1' }) },
      deadlineReminder: {
        findFirst: jest.fn().mockResolvedValue({ id: 'rem-1' }),
        update: jest.fn().mockResolvedValue({ id: 'rem-1', triggerAt: new Date('2026-12-28T04:30:00Z') }),
        create: jest.fn(),
        updateMany: jest.fn().mockResolvedValue({ count: 2 }),
      },
    };

    const service = new NotificationsService(prismaMock as never);
    await expect(
      service.registerToken({ uid: 'fb-1' }, { fcmToken: 'short', platform: 'ANDROID' }),
    ).rejects.toThrow(BadRequestException);

    const updated = await service.scheduleReminder(
      { uid: 'fb-1' },
      {
        recruitmentId: 'rec-1',
        reminderType: 'APPLICATION_CLOSING',
        triggerAtIso: '2026-12-28T04:30:00Z',
      },
    );
    expect(updated.id).toBe('rem-1');
    expect(prismaMock.deadlineReminder.update).toHaveBeenCalledTimes(1);
    expect(prismaMock.deadlineReminder.create).not.toHaveBeenCalled();

    const cancelled = await service.cancelRemindersForRecruitment('rec-1');
    expect(cancelled.cancelledCount).toBe(2);
    expect(service.buildDeduplicationKey('rec-1', 'EXAM_DATE', 4)).toBe('rec-1:EXAM_DATE:rev4');
  });
});
