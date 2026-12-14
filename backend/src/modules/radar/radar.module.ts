import { Controller, Get, Injectable, Module, Query, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiQuery, ApiTags } from '@nestjs/swagger';
import { ChangeEventType, SourceHealthStatus, VerificationState } from '@prisma/client';
import { PrismaService } from '../../prisma/prisma.service';
import { AdminRbacGuard, FirebaseAuthGuard, RequirePermissions } from '../auth/auth.guards';

export interface LiveRadarItemDto {
  id: string;
  title: string;
  authorityCode: string;
  authorityName: string;
  stateCodes: string[];
  statusBadge: 'DISCOVERED' | 'VERIFIED' | 'PUBLISHED';
  isOfficiallyVerified: boolean;
  category: string;
  officialUrl: string | null;
  vacancyCount: number | null;
  closingDateIso: string | null;
  timestampIso: string;
  note: string | null;
}

export interface StateActivityItemDto {
  stateCode: string;
  verifiedRecruitments: number;
  discoveredNotices: number;
}

export interface LiveRadarFeedDto {
  generatedAtIso: string;
  stateFilter: string | null;
  latestDiscoveredNotices: LiveRadarItemDto[];
  latestVerifiedRecruitments: LiveRadarItemDto[];
  latestPublishedVacancies: LiveRadarItemDto[];
  closingSoonApplications: LiveRadarItemDto[];
  latestResults: LiveRadarItemDto[];
  latestAdmitCards: LiveRadarItemDto[];
  recentAnswerKeys: LiveRadarItemDto[];
  examPostponements: LiveRadarItemDto[];
  importantCorrections: LiveRadarItemDto[];
  stateActivity: StateActivityItemDto[];
}

@Injectable()
export class RadarService {
  constructor(private readonly prisma: PrismaService) {}

  async getLiveRadarFeed(stateCode?: string): Promise<LiveRadarFeedDto> {
    const cleanState = stateCode?.trim().toUpperCase() || null;
    const now = new Date();
    const in14Days = new Date(now.getTime() + 14 * 24 * 60 * 60 * 1000);

    const stateRecFilter =
      cleanState && cleanState !== 'IN'
        ? { states: { some: { stateCode: { in: ['IN', cleanState] } } } }
        : {};

    const [
      rawDiscovered,
      verifiedRecs,
      publishedRecs,
      closingSoonRecs,
      results,
      admitCards,
      answerKeys,
      postponedEvents,
      changeEvents,
      recStateCounts,
      rawStateCounts,
    ] = await Promise.all([
      this.prisma.rawArticle.findMany({
        where: {
          verificationState: { in: [VerificationState.DISCOVERED, VerificationState.EXTRACTED, VerificationState.PENDING_REVIEW] },
          ...(cleanState && cleanState !== 'IN' ? { stateCode: { in: ['IN', cleanState] } } : {}),
        },
        include: { source: { include: { authority: true } } },
        orderBy: { retrievedAt: 'desc' },
        take: 15,
      }),
      this.prisma.recruitment.findMany({
        where: {
          deletedAt: null,
          verificationState: VerificationState.VERIFIED,
          ...stateRecFilter,
        },
        include: { authority: true, states: true, vacancyTotals: true, dates: true, officialLinks: true },
        orderBy: { updatedAt: 'desc' },
        take: 10,
      }),
      this.prisma.recruitment.findMany({
        where: {
          deletedAt: null,
          verificationState: VerificationState.PUBLISHED,
          ...stateRecFilter,
        },
        include: { authority: true, states: true, vacancyTotals: true, dates: true, officialLinks: true },
        orderBy: { publishedAt: 'desc' },
        take: 15,
      }),
      this.prisma.recruitment.findMany({
        where: {
          deletedAt: null,
          verificationState: { in: [VerificationState.VERIFIED, VerificationState.PUBLISHED] },
          dates: { some: { dateType: 'CLOSING', eventDate: { gte: now, lte: in14Days } } },
          ...stateRecFilter,
        },
        include: { authority: true, states: true, vacancyTotals: true, dates: true, officialLinks: true },
        orderBy: { updatedAt: 'desc' },
        take: 10,
      }),
      this.prisma.result.findMany({
        where: { verificationState: { in: [VerificationState.VERIFIED, VerificationState.PUBLISHED] } },
        include: { recruitment: { include: { authority: true, states: true } } },
        orderBy: { publishedAt: 'desc' },
        take: 10,
      }),
      this.prisma.newsArticle.findMany({
        where: {
          deletedAt: null,
          verificationState: { in: [VerificationState.VERIFIED, VerificationState.PUBLISHED] },
          category: { slug: { in: ['admit_card', 'admit-card'], mode: 'insensitive' } },
          ...(cleanState && cleanState !== 'IN' ? { stateCode: { in: ['IN', cleanState] } } : {}),
        },
        include: { source: true },
        orderBy: { publishedAt: 'desc' },
        take: 10,
      }),
      this.prisma.answerKey.findMany({
        where: { verificationState: { in: [VerificationState.VERIFIED, VerificationState.PUBLISHED] } },
        include: { recruitment: { include: { authority: true, states: true } } },
        orderBy: { publishedAt: 'desc' },
        take: 10,
      }),
      this.prisma.examEvent.findMany({
        where: {
          eventType: 'EXAM_POSTPONEMENT',
          recruitment: {
            deletedAt: null,
            verificationState: { in: [VerificationState.VERIFIED, VerificationState.PUBLISHED] },
          },
        },
        include: { recruitment: { include: { authority: true, states: true, officialLinks: true } } },
        orderBy: { startsAt: 'desc' },
        take: 10,
      }),
      this.prisma.sourceChangeEvent.findMany({
        where: {
          changeType: {
            in: [
              ChangeEventType.CORRECTED_NOTIFICATION,
              ChangeEventType.DEADLINE_EXTENSION,
              ChangeEventType.VACANCY_CHANGE,
              ChangeEventType.ELIGIBILITY_CHANGE,
              ChangeEventType.EXAM_POSTPONEMENT,
              ChangeEventType.RECRUITMENT_CANCELLATION,
            ],
          },
        },
        include: { source: { include: { authority: true } } },
        orderBy: { detectedAt: 'desc' },
        take: 15,
      }),
      this.prisma.recruitmentState.groupBy({
        by: ['stateCode'],
        where: {
          recruitment: {
            deletedAt: null,
            verificationState: { in: [VerificationState.VERIFIED, VerificationState.PUBLISHED] },
          },
        },
        _count: { stateCode: true },
      }),
      this.prisma.rawArticle.groupBy({
        by: ['stateCode'],
        where: { verificationState: VerificationState.DISCOVERED },
        _count: { stateCode: true },
      }),
    ]);

    const mapRecruitment = (
      r: (typeof publishedRecs)[number],
      badge: 'VERIFIED' | 'PUBLISHED',
    ): LiveRadarItemDto => {
      const closing = r.dates.find((d) => d.dateType === 'CLOSING')?.eventDate ?? null;
      const totalVac = r.vacancyTotals.reduce((acc, v) => acc + v.totalCount, 0);
      return {
        id: r.id,
        title: r.title,
        authorityCode: r.authority.code,
        authorityName: r.authority.name,
        stateCodes: r.states.map((s) => s.stateCode),
        statusBadge: badge,
        isOfficiallyVerified: true,
        category: 'VACANCY',
        officialUrl: r.officialLinks[0]?.url ?? null,
        vacancyCount: totalVac > 0 ? totalVac : null,
        closingDateIso: closing ? closing.toISOString() : null,
        timestampIso: (r.publishedAt ?? r.updatedAt).toISOString(),
        note: `Ref: ${r.referenceNumber}`,
      };
    };

    // Never mark raw discovered notices as officially verified!
    const latestDiscoveredNotices: LiveRadarItemDto[] = rawDiscovered.map((raw) => ({
      id: raw.id,
      title: raw.headline,
      authorityCode: raw.source.authority.code,
      authorityName: raw.source.authority.name,
      stateCodes: [raw.stateCode],
      statusBadge: 'DISCOVERED',
      isOfficiallyVerified: false,
      category: raw.categorySlug.toUpperCase(),
      officialUrl: raw.originalUrl,
      vacancyCount: null,
      closingDateIso: null,
      timestampIso: raw.retrievedAt.toISOString(),
      note: 'Unverified discovery awaiting human verification',
    }));

    const examPostponements: LiveRadarItemDto[] = [
      ...postponedEvents.map((ev) => ({
        id: ev.id,
        title: ev.title,
        authorityCode: ev.recruitment.authority.code,
        authorityName: ev.recruitment.authority.name,
        stateCodes: ev.recruitment.states.map((s) => s.stateCode),
        statusBadge: 'PUBLISHED' as const,
        isOfficiallyVerified: true,
        category: 'EXAM_POSTPONEMENT',
        officialUrl: ev.recruitment.officialLinks[0]?.url ?? null,
        vacancyCount: null,
        closingDateIso: ev.startsAt.toISOString(),
        timestampIso: ev.startsAt.toISOString(),
        note: ev.isCancelled ? 'Cancelled' : 'Rescheduled / Postponed',
      })),
      ...changeEvents
        .filter(
          (c) =>
            c.changeType === ChangeEventType.EXAM_POSTPONEMENT ||
            c.changeType === ChangeEventType.RECRUITMENT_CANCELLATION,
        )
        .map((c) => ({
          id: c.id,
          title: c.summary,
          authorityCode: c.source.authority.code,
          authorityName: c.source.authority.name,
          stateCodes: [c.source.stateCode],
          statusBadge: (c.requiresReview ? 'DISCOVERED' : 'VERIFIED') as 'DISCOVERED' | 'VERIFIED',
          isOfficiallyVerified: !c.requiresReview,
          category: c.changeType,
          officialUrl: c.officialUrl,
          vacancyCount: null,
          closingDateIso: null,
          timestampIso: c.detectedAt.toISOString(),
          note: c.requiresReview ? 'Detected change pending verification' : 'Verified update',
        })),
    ];

    const importantCorrections: LiveRadarItemDto[] = changeEvents
      .filter(
        (c) =>
          c.changeType !== ChangeEventType.EXAM_POSTPONEMENT &&
          c.changeType !== ChangeEventType.RECRUITMENT_CANCELLATION,
      )
      .map((c) => ({
        id: c.id,
        title: c.summary,
        authorityCode: c.source.authority.code,
        authorityName: c.source.authority.name,
        stateCodes: [c.source.stateCode],
        statusBadge: (c.requiresReview ? 'DISCOVERED' : 'VERIFIED') as 'DISCOVERED' | 'VERIFIED',
        isOfficiallyVerified: !c.requiresReview,
        category: c.changeType,
        officialUrl: c.officialUrl,
        vacancyCount: null,
        closingDateIso: null,
        timestampIso: c.detectedAt.toISOString(),
        note: c.requiresReview ? 'Pending human verification' : 'Verified correction',
      }));

    // Merge state-wise recruitment & discovered counts
    const stateMap = new Map<string, StateActivityItemDto>();
    for (const row of recStateCounts) {
      stateMap.set(row.stateCode, {
        stateCode: row.stateCode,
        verifiedRecruitments: row._count.stateCode,
        discoveredNotices: 0,
      });
    }
    for (const row of rawStateCounts) {
      const existing = stateMap.get(row.stateCode) ?? {
        stateCode: row.stateCode,
        verifiedRecruitments: 0,
        discoveredNotices: 0,
      };
      existing.discoveredNotices = row._count.stateCode;
      stateMap.set(row.stateCode, existing);
    }

    const stateActivity = Array.from(stateMap.values()).sort(
      (a, b) =>
        b.verifiedRecruitments + b.discoveredNotices - (a.verifiedRecruitments + a.discoveredNotices),
    );

    return {
      generatedAtIso: now.toISOString(),
      stateFilter: cleanState,
      latestDiscoveredNotices,
      latestVerifiedRecruitments: verifiedRecs.map((r) => mapRecruitment(r, 'VERIFIED')),
      latestPublishedVacancies: publishedRecs.map((r) => mapRecruitment(r, 'PUBLISHED')),
      closingSoonApplications: closingSoonRecs.map((r) =>
        mapRecruitment(
          r,
          r.verificationState === VerificationState.PUBLISHED ? 'PUBLISHED' : 'VERIFIED',
        ),
      ),
      latestResults: results.map((res) => ({
        id: res.id,
        title: res.title,
        authorityCode: res.recruitment.authority.code,
        authorityName: res.recruitment.authority.name,
        stateCodes: res.recruitment.states.map((s) => s.stateCode),
        statusBadge: res.verificationState === VerificationState.PUBLISHED ? 'PUBLISHED' : 'VERIFIED',
        isOfficiallyVerified: true,
        category: 'RESULT',
        officialUrl: res.officialUrl,
        vacancyCount: null,
        closingDateIso: null,
        timestampIso: res.publishedAt.toISOString(),
        note: res.recruitment.title,
      })),
      latestAdmitCards: admitCards.map((ac) => ({
        id: ac.id,
        title: ac.title,
        authorityCode: ac.source.name.slice(0, 12).toUpperCase(),
        authorityName: ac.source.name,
        stateCodes: [ac.stateCode],
        statusBadge: ac.verificationState === VerificationState.PUBLISHED ? 'PUBLISHED' : 'VERIFIED',
        isOfficiallyVerified: true,
        category: 'ADMIT_CARD',
        officialUrl: ac.sourceUrl,
        vacancyCount: null,
        closingDateIso: null,
        timestampIso: ac.publishedAt.toISOString(),
        note: ac.summary,
      })),
      recentAnswerKeys: answerKeys.map((ak) => ({
        id: ak.id,
        title: ak.title,
        authorityCode: ak.recruitment.authority.code,
        authorityName: ak.recruitment.authority.name,
        stateCodes: ak.recruitment.states.map((s) => s.stateCode),
        statusBadge: ak.verificationState === VerificationState.PUBLISHED ? 'PUBLISHED' : 'VERIFIED',
        isOfficiallyVerified: true,
        category: 'ANSWER_KEY',
        officialUrl: ak.officialUrl,
        vacancyCount: null,
        closingDateIso: null,
        timestampIso: ak.publishedAt.toISOString(),
        note: ak.recruitment.title,
      })),
      examPostponements,
      importantCorrections,
      stateActivity,
    };
  }

  async getAdminSourceHealthSnapshot() {
    const [totalSources, activeSources, healthySources, degradedSources, failingSources, unresolvedAlerts] =
      await Promise.all([
        this.prisma.source.count(),
        this.prisma.source.count({ where: { isActive: true } }),
        this.prisma.source.count({ where: { healthStatus: SourceHealthStatus.HEALTHY } }),
        this.prisma.source.count({ where: { healthStatus: SourceHealthStatus.DEGRADED } }),
        this.prisma.source.count({ where: { healthStatus: SourceHealthStatus.FAILING } }),
        this.prisma.adminAlert.count({ where: { isResolved: false } }),
      ]);

    return {
      totalSources,
      activeSources,
      healthySources,
      degradedSources,
      failingSources,
      unresolvedAlerts,
    };
  }
}

@ApiTags('StudentHelper Live Radar')
@Controller('radar')
export class RadarController {
  constructor(private readonly service: RadarService) {}

  @Get('live')
  @ApiOperation({
    summary:
      'StudentHelper Live Radar feed clearly distinguishing DISCOVERED (unverified), VERIFIED, and PUBLISHED updates',
  })
  @ApiQuery({ name: 'state', required: false })
  liveFeed(@Query('state') state?: string) {
    return this.service.getLiveRadarFeed(state);
  }

  @Get('admin-health')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('source:read')
  @ApiOperation({ summary: 'Admin-only source health metrics for Live Radar' })
  adminHealth() {
    return this.service.getAdminSourceHealthSnapshot();
  }
}

@Module({
  controllers: [RadarController],
  providers: [RadarService],
  exports: [RadarService],
})
export class RadarModule {}
