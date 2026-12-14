import { ChangeEventType, VerificationState } from '@prisma/client';
import { RadarService } from '../src/modules/radar/radar.module';

describe('Milestone 12: StudentHelper Live Radar', () => {
  it('clearly distinguishes DISCOVERED (unverified), VERIFIED, and PUBLISHED items across all radar sections', async () => {
    const mockPrisma = {
      rawArticle: {
        findMany: jest.fn(async () => [
          {
            id: 'raw-1',
            headline: 'CGPSC Draft Notification Discovered',
            originalUrl: 'https://psc.cg.gov.in/notice.pdf',
            stateCode: 'CG',
            categorySlug: 'recruitment',
            retrievedAt: new Date('2026-06-15T10:00:00Z'),
            source: { authority: { code: 'CGPSC', name: 'Chhattisgarh PSC' } },
          },
        ]),
        groupBy: jest.fn(async () => [{ stateCode: 'CG', _count: { stateCode: 3 } }]),
      },
      recruitment: {
        findMany: jest
          .fn()
          .mockResolvedValueOnce([
            // VERIFIED
            {
              id: 'rec-v1',
              referenceNumber: 'MPPSC/2026/02',
              title: 'MPPSC State Service 2026',
              verificationState: VerificationState.VERIFIED,
              publishedAt: null,
              updatedAt: new Date('2026-06-15T11:00:00Z'),
              authority: { code: 'MPPSC', name: 'Madhya Pradesh PSC' },
              states: [{ stateCode: 'MP' }],
              vacancyTotals: [{ totalCount: 220 }],
              dates: [{ dateType: 'CLOSING', eventDate: new Date('2026-07-20T00:00:00Z') }],
              officialLinks: [{ url: 'https://mppsc.mp.gov.in/notice' }],
            },
          ])
          .mockResolvedValueOnce([
            // PUBLISHED
            {
              id: 'rec-p1',
              referenceNumber: 'SSC/CGL/2026/01',
              title: 'SSC CGL 2026',
              verificationState: VerificationState.PUBLISHED,
              publishedAt: new Date('2026-06-15T12:00:00Z'),
              updatedAt: new Date('2026-06-15T12:00:00Z'),
              authority: { code: 'SSC', name: 'Staff Selection Commission' },
              states: [{ stateCode: 'IN' }],
              vacancyTotals: [{ totalCount: 14582 }],
              dates: [{ dateType: 'CLOSING', eventDate: new Date('2026-06-22T00:00:00Z') }],
              officialLinks: [{ url: 'https://ssc.gov.in/cgl' }],
            },
          ])
          .mockResolvedValueOnce([]), // closing soon
      },
      result: { findMany: jest.fn(async () => []) },
      newsArticle: { findMany: jest.fn(async () => []) },
      answerKey: { findMany: jest.fn(async () => []) },
      examEvent: { findMany: jest.fn(async () => []) },
      sourceChangeEvent: {
        findMany: jest.fn(async () => [
          {
            id: 'chg-1',
            changeType: ChangeEventType.DEADLINE_EXTENSION,
            summary: 'Deadline extended to 2026-07-31',
            officialUrl: 'https://ssc.gov.in/ext.pdf',
            requiresReview: true,
            detectedAt: new Date('2026-06-16T00:00:00Z'),
            source: { stateCode: 'IN', authority: { code: 'SSC', name: 'SSC' } },
          },
        ]),
      },
      recruitmentState: {
        groupBy: jest.fn(async () => [
          { stateCode: 'CG', _count: { stateCode: 2 } },
          { stateCode: 'IN', _count: { stateCode: 5 } },
        ]),
      },
    };

    const service = new RadarService(mockPrisma as never);
    const feed = await service.getLiveRadarFeed();

    // Discovered notices MUST NEVER be marked officially verified
    expect(feed.latestDiscoveredNotices).toHaveLength(1);
    expect(feed.latestDiscoveredNotices[0].statusBadge).toBe('DISCOVERED');
    expect(feed.latestDiscoveredNotices[0].isOfficiallyVerified).toBe(false);

    // Verified & Published items properly distinguished
    expect(feed.latestVerifiedRecruitments[0].statusBadge).toBe('VERIFIED');
    expect(feed.latestVerifiedRecruitments[0].isOfficiallyVerified).toBe(true);
    expect(feed.latestPublishedVacancies[0].statusBadge).toBe('PUBLISHED');
    expect(feed.latestPublishedVacancies[0].vacancyCount).toBe(14582);

    // Pending correction stays DISCOVERED / unverified
    expect(feed.importantCorrections[0].statusBadge).toBe('DISCOVERED');
    expect(feed.importantCorrections[0].isOfficiallyVerified).toBe(false);

    // State activity merged accurately
    const cgActivity = feed.stateActivity.find((s) => s.stateCode === 'CG');
    expect(cgActivity).toEqual({ stateCode: 'CG', verifiedRecruitments: 2, discoveredNotices: 3 });
  });
});
