import {
  matchesUserPreferences,
  NotificationDispatcherService,
  VerifiedUpdateNotificationPayload,
} from '../src/modules/notifications/notification-dispatcher.service';
import { TypesenseSearchService } from '../src/modules/search/search.module';

describe('Milestone 11: Real-Time Distribution, Personalized FCM & Search Indexing', () => {
  const sampleCgRecruitment: VerifiedUpdateNotificationPayload = {
    entityType: 'RECRUITMENT',
    entityId: 'rec-cg-1',
    eventType: 'NEW_RECRUITMENT',
    revisionNumber: 1,
    title: 'CGPSC State Service Examination 2026',
    body: '242 vacancies verified. Apply before 2026-07-31.',
    authorityCode: 'CGPSC',
    stateCodes: ['CG'],
    categorySlug: 'state-psc',
  };

  it('strictly filters personalized notifications by state, authority, exam interests, and opt-out toggles', () => {
    // Master opt-out
    expect(
      matchesUserPreferences(
        {
          notificationsEnabled: false,
          preferredStates: ['CG'],
          preferredAuthorities: ['CGPSC'],
          examInterests: [],
          newsAlertsEnabled: true,
          resultAlertsEnabled: true,
          deadlineAlertsEnabled: true,
        },
        sampleCgRecruitment,
      ),
    ).toBe(false);

    // Matching state + authority
    expect(
      matchesUserPreferences(
        {
          notificationsEnabled: true,
          preferredStates: ['CG', 'MP'],
          preferredAuthorities: ['CGPSC', 'SSC'],
          examInterests: ['State Service'],
          newsAlertsEnabled: true,
          resultAlertsEnabled: true,
          deadlineAlertsEnabled: true,
        },
        sampleCgRecruitment,
      ),
    ).toBe(true);

    // Non-matching state
    expect(
      matchesUserPreferences(
        {
          notificationsEnabled: true,
          preferredStates: ['MH'],
          preferredAuthorities: [],
          examInterests: [],
          newsAlertsEnabled: true,
          resultAlertsEnabled: true,
          deadlineAlertsEnabled: true,
        },
        sampleCgRecruitment,
      ),
    ).toBe(false);

    // Result alert toggle respected
    expect(
      matchesUserPreferences(
        {
          notificationsEnabled: true,
          preferredStates: ['CG'],
          preferredAuthorities: [],
          examInterests: [],
          newsAlertsEnabled: true,
          resultAlertsEnabled: false,
          deadlineAlertsEnabled: true,
        },
        { ...sampleCgRecruitment, eventType: 'NEW_RESULT' },
      ),
    ).toBe(false);

    // Minor source change MUST be suppressed
    expect(
      matchesUserPreferences(null, { ...sampleCgRecruitment, eventType: 'MINOR_SOURCE_CHANGE' }),
    ).toBe(false);
  });

  it('deduplicates notifications via dedupeKey and reports SKIPPED_FCM_UNCONFIGURED honestly when FCM is unconfigured', async () => {
    const dispatchCreate = jest.fn(async ({ data }) => ({ id: 'disp-1', ...data }));
    const mockPrisma = {
      notificationDispatch: {
        findUnique: jest
          .fn()
          .mockResolvedValueOnce(null) // first run
          .mockResolvedValueOnce({ id: 'disp-1', status: 'SKIPPED_FCM_UNCONFIGURED' }), // duplicate run
        create: dispatchCreate,
      },
      user: {
        findMany: jest.fn(async () => [
          {
            id: 'u-1',
            preferences: {
              notificationsEnabled: true,
              preferredStates: ['CG'],
              preferredAuthorities: ['CGPSC'],
              examInterests: [],
              newsAlertsEnabled: true,
              resultAlertsEnabled: true,
              deadlineAlertsEnabled: true,
            },
            notificationTokens: [{ fcmToken: 'token-abc-123456' }],
          },
          {
            id: 'u-2',
            preferences: {
              notificationsEnabled: true,
              preferredStates: ['TN'],
              preferredAuthorities: [],
              examInterests: [],
              newsAlertsEnabled: true,
              resultAlertsEnabled: true,
              deadlineAlertsEnabled: true,
            },
            notificationTokens: [{ fcmToken: 'token-other-999' }],
          },
        ]),
      },
      adminAlert: { create: jest.fn() },
    };

    const dispatcher = new NotificationDispatcherService(mockPrisma as never, {
      getMessaging: () => null,
    } as never);

    const first = await dispatcher.dispatchVerifiedUpdate(sampleCgRecruitment);
    expect(first.skipped).toBe(false);
    expect(dispatchCreate).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({
          dedupeKey: 'RECRUITMENT:rec-cg-1:NEW_RECRUITMENT:rev1',
          targetUserCount: 1,
          status: 'SKIPPED_FCM_UNCONFIGURED',
        }),
      }),
    );

    // Duplicate call MUST be skipped
    const duplicate = await dispatcher.dispatchVerifiedUpdate(sampleCgRecruitment);
    expect(duplicate.skipped).toBe(true);
    expect(duplicate.reason).toBe('ALREADY_DISPATCHED');
  });

  it('delivers via FCM multicast when configured and raises AdminAlert on delivery failures', async () => {
    const alertCreate = jest.fn(async () => ({}));
    const dispatchCreate = jest.fn(async ({ data }) => ({ id: 'disp-2', ...data }));
    const mockPrisma = {
      notificationDispatch: {
        findUnique: jest.fn(async () => null),
        create: dispatchCreate,
      },
      user: {
        findMany: jest.fn(async () => [
          {
            id: 'u-1',
            preferences: null,
            notificationTokens: [{ fcmToken: 'tok-1' }, { fcmToken: 'tok-2' }],
          },
        ]),
      },
      adminAlert: { create: alertCreate },
    };

    const mockMessaging = {
      sendEachForMulticast: jest.fn(async () => ({ successCount: 1, failureCount: 1 })),
    };

    const dispatcher = new NotificationDispatcherService(mockPrisma as never, {
      getMessaging: () => mockMessaging,
    } as never);

    const res = await dispatcher.dispatchVerifiedUpdate(sampleCgRecruitment);
    expect(res.skipped).toBe(false);
    expect(dispatchCreate).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({
          successCount: 1,
          failureCount: 1,
          status: 'PARTIAL_FAILURE',
        }),
      }),
    );
    expect(alertCreate).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({ category: 'FCM_DELIVERY_FAILURE' }),
      }),
    );
  });

  it('tracks feed cache invalidation versions and reports honest POSTGRES_FALLBACK status when Typesense is unconfigured', async () => {
    const search = new TypesenseSearchService();
    const vBefore = search.getFeedCacheVersions();
    search.invalidateFeedCache('recruitments');
    const vAfter = search.getFeedCacheVersions();
    expect(vAfter.recruitments).toBe(vBefore.recruitments + 1);
    expect(vAfter.radar).toBe(vBefore.radar + 1);

    const status = await search.getIndexStatus();
    expect(status.configured).toBe(false);
    expect(status.status).toBe('POSTGRES_FALLBACK');
  });
});
