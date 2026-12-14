import { Injectable, Logger, Optional } from '@nestjs/common';
import { PrismaService } from '../../prisma/prisma.service';
import { FirebaseAdminService } from '../auth/firebase-admin.service';

export type VerifiedBroadcastEventType =
  | 'NEW_RECRUITMENT'
  | 'DEADLINE_EXTENSION'
  | 'EXAM_POSTPONEMENT'
  | 'RECRUITMENT_CANCELLATION'
  | 'NEW_RESULT'
  | 'NEW_ANSWER_KEY'
  | 'NEW_ADMIT_CARD'
  | 'NEW_NEWS'
  | 'MINOR_SOURCE_CHANGE';

export interface VerifiedUpdateNotificationPayload {
  entityType: 'RECRUITMENT' | 'NEWS_ARTICLE' | 'RESULT' | 'ADMIT_CARD' | 'ANSWER_KEY';
  entityId: string;
  eventType: VerifiedBroadcastEventType;
  revisionNumber: number;
  title: string;
  body: string;
  authorityCode?: string;
  stateCodes?: string[];
  categorySlug?: string;
  officialUrl?: string;
}

export interface UserNotificationPreferenceShape {
  notificationsEnabled: boolean;
  preferredStates: string[];
  preferredAuthorities: string[];
  examInterests: string[];
  newsAlertsEnabled: boolean;
  resultAlertsEnabled: boolean;
  deadlineAlertsEnabled: boolean;
}

const NOTIFIABLE_EVENTS = new Set<VerifiedBroadcastEventType>([
  'NEW_RECRUITMENT',
  'DEADLINE_EXTENSION',
  'EXAM_POSTPONEMENT',
  'RECRUITMENT_CANCELLATION',
  'NEW_RESULT',
  'NEW_ANSWER_KEY',
  'NEW_ADMIT_CARD',
  'NEW_NEWS',
]);

/**
 * Pure deterministic preference filter ensuring users only receive alerts matching
 * their chosen states, authorities, exam interests, and alert category toggles.
 */
export function matchesUserPreferences(
  pref: UserNotificationPreferenceShape | null | undefined,
  payload: VerifiedUpdateNotificationPayload,
): boolean {
  if (!NOTIFIABLE_EVENTS.has(payload.eventType)) {
    return false;
  }

  // If no preference row exists yet, default to opt-in for major verified alerts
  if (!pref) return true;

  if (!pref.notificationsEnabled) return false;

  if (payload.eventType === 'NEW_NEWS' && !pref.newsAlertsEnabled) return false;
  if (
    (payload.eventType === 'NEW_RESULT' ||
      payload.eventType === 'NEW_ANSWER_KEY' ||
      payload.eventType === 'NEW_ADMIT_CARD') &&
    !pref.resultAlertsEnabled
  ) {
    return false;
  }
  if (
    (payload.eventType === 'DEADLINE_EXTENSION' ||
      payload.eventType === 'EXAM_POSTPONEMENT' ||
      payload.eventType === 'RECRUITMENT_CANCELLATION') &&
    !pref.deadlineAlertsEnabled
  ) {
    return false;
  }

  // State matching: empty preferredStates means all states; 'IN' announcements match all states
  if (pref.preferredStates.length > 0 && payload.stateCodes && payload.stateCodes.length > 0) {
    const upperPrefStates = new Set(pref.preferredStates.map((s) => s.toUpperCase()));
    const payloadUpper = payload.stateCodes.map((s) => s.toUpperCase());
    const matchesState =
      payloadUpper.includes('IN') ||
      upperPrefStates.has('IN') ||
      payloadUpper.some((s) => upperPrefStates.has(s));
    if (!matchesState) return false;
  }

  // Authority matching
  if (pref.preferredAuthorities.length > 0 && payload.authorityCode) {
    const upperAuth = new Set(pref.preferredAuthorities.map((a) => a.toUpperCase()));
    if (!upperAuth.has(payload.authorityCode.toUpperCase())) {
      return false;
    }
  }

  // Exam interest keyword matching
  if (pref.examInterests.length > 0) {
    const haystack = `${payload.title} ${payload.authorityCode ?? ''} ${payload.categorySlug ?? ''}`.toLowerCase();
    const matchesInterest = pref.examInterests.some((interest) =>
      haystack.includes(interest.trim().toLowerCase()),
    );
    if (!matchesInterest) return false;
  }

  return true;
}

@Injectable()
export class NotificationDispatcherService {
  private readonly logger = new Logger(NotificationDispatcherService.name);

  constructor(
    private readonly prisma: PrismaService,
    @Optional() private readonly firebaseAdmin?: FirebaseAdminService,
  ) {}

  buildDedupeKey(payload: VerifiedUpdateNotificationPayload): string {
    return `${payload.entityType}:${payload.entityId}:${payload.eventType}:rev${payload.revisionNumber}`;
  }

  listDispatches(limit = 50) {
    return this.prisma.notificationDispatch.findMany({
      orderBy: { dispatchedAt: 'desc' },
      take: Math.min(200, Math.max(1, limit)),
    });
  }

  /**
   * Dispatches personalized, deduplicated FCM notifications for verified published updates.
   * - Never notifies on MINOR_SOURCE_CHANGE.
   * - Strictly deduplicates using NotificationDispatch.dedupeKey.
   * - Respects every user's state/authority/exam/category preference.
   * - Reports SKIPPED_FCM_UNCONFIGURED honestly if Firebase Admin messaging is unavailable.
   */
  async dispatchVerifiedUpdate(payload: VerifiedUpdateNotificationPayload) {
    if (!NOTIFIABLE_EVENTS.has(payload.eventType)) {
      return { skipped: true, reason: 'MINOR_CHANGE_SUPPRESSED', dedupeKey: null };
    }

    const dedupeKey = this.buildDedupeKey(payload);
    const existing = await this.prisma.notificationDispatch.findUnique({
      where: { dedupeKey },
    });
    if (existing) {
      return {
        skipped: true,
        reason: 'ALREADY_DISPATCHED',
        dedupeKey,
        dispatchId: existing.id,
      };
    }

    // Fetch users with at least one registered FCM token and their notification preferences
    const usersWithTokens = await this.prisma.user.findMany({
      where: {
        isActive: true,
        notificationTokens: { some: {} },
      },
      include: {
        preferences: true,
        notificationTokens: true,
      },
      take: 2000,
    });

    const matchedTokens: string[] = [];
    let matchedUserCount = 0;
    for (const user of usersWithTokens) {
      if (matchesUserPreferences(user.preferences, payload)) {
        matchedUserCount++;
        for (const t of user.notificationTokens) {
          matchedTokens.push(t.fcmToken);
        }
      }
    }

    if (matchedTokens.length === 0) {
      const saved = await this.prisma.notificationDispatch.create({
        data: {
          dedupeKey,
          entityType: payload.entityType,
          entityId: payload.entityId,
          eventType: payload.eventType,
          targetUserCount: 0,
          successCount: 0,
          failureCount: 0,
          status: 'NO_MATCHING_SUBSCRIBERS',
        },
      });
      return { skipped: false, dispatch: saved };
    }

    const messaging = this.firebaseAdmin?.getMessaging() ?? null;
    if (!messaging) {
      const saved = await this.prisma.notificationDispatch.create({
        data: {
          dedupeKey,
          entityType: payload.entityType,
          entityId: payload.entityId,
          eventType: payload.eventType,
          targetUserCount: matchedUserCount,
          successCount: 0,
          failureCount: 0,
          status: 'SKIPPED_FCM_UNCONFIGURED',
          errorMessage: 'Firebase Admin messaging credentials are not configured on this server.',
        },
      });
      return { skipped: false, dispatch: saved };
    }

    let successCount = 0;
    let failureCount = 0;
    let errorMessage: string | null = null;

    // FCM sendEachForMulticast supports up to 500 tokens per batch
    for (let i = 0; i < matchedTokens.length; i += 500) {
      const batch = matchedTokens.slice(i, i + 500);
      try {
        const res = await messaging.sendEachForMulticast({
          tokens: batch,
          notification: {
            title: payload.title.slice(0, 120),
            body: payload.body.slice(0, 220),
          },
          data: {
            entityType: payload.entityType,
            entityId: payload.entityId,
            eventType: payload.eventType,
            authorityCode: payload.authorityCode ?? '',
            officialUrl: payload.officialUrl ?? '',
          },
        });
        successCount += res.successCount;
        failureCount += res.failureCount;
      } catch (err) {
        failureCount += batch.length;
        errorMessage = err instanceof Error ? err.message : String(err);
        this.logger.warn(`FCM multicast batch failed: ${errorMessage}`);
      }
    }

    const status =
      failureCount === 0
        ? 'DELIVERED'
        : successCount > 0
          ? 'PARTIAL_FAILURE'
          : 'FAILED';

    const saved = await this.prisma.notificationDispatch.create({
      data: {
        dedupeKey,
        entityType: payload.entityType,
        entityId: payload.entityId,
        eventType: payload.eventType,
        targetUserCount: matchedUserCount,
        successCount,
        failureCount,
        status,
        errorMessage: errorMessage ? errorMessage.slice(0, 400) : null,
      },
    });

    if (failureCount > 0) {
      await this.prisma.adminAlert.create({
        data: {
          severity: 'WARNING',
          category: 'FCM_DELIVERY_FAILURE',
          message: `FCM dispatch ${dedupeKey} had ${failureCount} delivery failure(s) out of ${matchedTokens.length} tokens.`,
          metadata: { dispatchId: saved.id, failureCount, successCount },
        },
      });
    }

    return { skipped: false, dispatch: saved };
  }
}
