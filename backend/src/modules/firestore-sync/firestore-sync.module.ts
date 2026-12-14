import {
  Controller,
  Get,
  Injectable,
  Logger,
  Module,
  Post,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { VerificationState } from '@prisma/client';
import { PrismaService } from '../../prisma/prisma.service';
import { AdminRbacGuard, FirebaseAuthGuard, RequirePermissions } from '../auth/auth.guards';
import { AuthModule } from '../auth/auth.module';
import { FirebaseAdminService } from '../auth/firebase-admin.service';
import { RadarModule, RadarService } from '../radar/radar.module';

/**
 * Mirrors verified StudentHelper content from PostgreSQL into Firebase Cloud Firestore
 * (`recruitments`, `news_notices`, `exam_calendar_events`, `live_radar/latest`, `authorities`)
 * so Android devices can run directly against Firebase Cloud Firestore with zero PC server.
 */
@Injectable()
export class FirestoreSyncService {
  private readonly logger = new Logger(FirestoreSyncService.name);

  constructor(
    private readonly prisma: PrismaService,
    private readonly firebaseAdmin: FirebaseAdminService,
    private readonly radarService: RadarService,
  ) {}

  getStatus() {
    const configured = Boolean(this.firebaseAdmin.getFirestore());
    return {
      configured,
      status: configured ? 'CONNECTED' : 'FIREBASE_ADMIN_UNCONFIGURED',
    };
  }

  async syncRecruitmentToFirestore(recruitmentId: string): Promise<{ synced: boolean; reason?: string }> {
    const db = this.firebaseAdmin.getFirestore();
    if (!db) {
      return { synced: false, reason: 'FIREBASE_ADMIN_UNCONFIGURED' };
    }

    const r = await this.prisma.recruitment.findUnique({
      where: { id: recruitmentId },
      include: {
        authority: true,
        category: true,
        states: true,
        dates: true,
        vacancyTotals: true,
        ageRules: true,
        ageRelaxations: true,
        qualificationRules: true,
        applicationFees: true,
        selectionStages: { orderBy: { stageOrder: 'asc' } },
        recruitmentDocuments: true,
        officialLinks: true,
      },
    });
    if (!r) return { synced: false, reason: 'NOT_FOUND' };

    const opening = r.dates.find((d) => d.dateType === 'OPENING')?.eventDate ?? null;
    const closing = r.dates.find((d) => d.dateType === 'CLOSING')?.eventDate ?? null;
    const totalVac = r.vacancyTotals.reduce((acc, v) => acc + v.totalCount, 0);
    const firstAge = r.ageRules[0];
    const notifUrl =
      r.officialLinks.find((l) => l.linkType.includes('NOTIFICATION'))?.url ?? null;
    const applyUrl =
      r.officialLinks.find((l) => l.linkType.includes('APPLY'))?.url ??
      r.officialLinks[0]?.url ??
      null;

    await db.collection('recruitments').doc(r.id).set(
      {
        id: r.id,
        referenceNumber: r.referenceNumber,
        title: r.title,
        authorityId: r.authorityId,
        authorityCode: r.authority.code,
        authorityName: r.authority.name,
        category: r.authority.category,
        stateCodes: r.states.map((s) => s.stateCode),
        vacancyCount: totalVac > 0 ? totalVac : null,
        qualificationSummary: r.qualificationRules.map((q) => q.requiredLevel).join('; ') || null,
        ageLimitSummary: firstAge ? `${firstAge.minAgeYears}-${firstAge.maxAgeYears} years` : null,
        categoryRelaxationsSummary:
          r.ageRelaxations.map((x) => `${x.categoryCode}: +${x.relaxationYears}y`).join(', ') || null,
        applicationFeeSummary:
          r.applicationFees.map((f) => `${f.categoryLabel}: Rs.${f.amountInr}`).join(', ') || null,
        salarySummary: r.salarySummary ?? null,
        selectionProcedure: r.selectionStages.map((s) => s.stageName),
        openingDateIso: opening ? opening.toISOString().slice(0, 10) : null,
        closingDateIso: closing ? closing.toISOString().slice(0, 10) : null,
        examDateIso: null,
        officialNotificationUrl: notifUrl,
        officialApplicationUrl: applyUrl,
        verificationStatus: r.verificationState,
        lastVerifiedAtIso: r.lastVerifiedAt ? r.lastVerifiedAt.toISOString() : null,
        revisionNumber: r.revisionNumber,
        revisionNotes: null,
        isMachineTranslated: false,
      },
      { merge: true },
    );

    for (const spec of r.recruitmentDocuments) {
      await db
        .collection('recruitments')
        .doc(r.id)
        .collection('document_specs')
        .doc(spec.id)
        .set(
          {
            id: spec.id,
            recruitmentId: r.id,
            documentType: spec.documentType,
            label: spec.label,
            widthPx: spec.widthPx,
            heightPx: spec.heightPx,
            minSizeKb: spec.minSizeKb,
            maxSizeKb: spec.maxSizeKb,
            allowedFormats: spec.allowedFormats,
            backgroundRequirement: spec.backgroundRequirement,
          },
          { merge: true },
        );
    }

    await this.syncLiveRadarSnapshot();
    return { synced: true };
  }

  async syncNewsArticleToFirestore(newsArticleId: string): Promise<{ synced: boolean; reason?: string }> {
    const db = this.firebaseAdmin.getFirestore();
    if (!db) {
      return { synced: false, reason: 'FIREBASE_ADMIN_UNCONFIGURED' };
    }

    const article = await this.prisma.newsArticle.findUnique({
      where: { id: newsArticleId },
      include: { category: true, source: true },
    });
    if (!article) return { synced: false, reason: 'NOT_FOUND' };

    await db.collection('news_notices').doc(article.id).set(
      {
        id: article.id,
        type: article.category.slug.toUpperCase().replace(/-/g, '_'),
        title: article.title,
        summary: article.summary,
        authorityName: article.source.name,
        stateCode: article.stateCode,
        sourceUrl: article.sourceUrl,
        publishedAtIso: article.publishedAt.toISOString(),
        retrievedAtIso: article.retrievedAt.toISOString(),
        verificationStatus: article.verificationState,
        revisionNumber: article.revisionNumber,
        relatedRecruitmentId: null,
        isMachineTranslated: false,
      },
      { merge: true },
    );

    await this.syncLiveRadarSnapshot();
    return { synced: true };
  }

  async syncLiveRadarSnapshot(): Promise<{ synced: boolean; reason?: string }> {
    const db = this.firebaseAdmin.getFirestore();
    if (!db) {
      return { synced: false, reason: 'FIREBASE_ADMIN_UNCONFIGURED' };
    }
    const feed = await this.radarService.getLiveRadarFeed();
    await db.collection('live_radar').doc('latest').set(feed, { merge: true });
    return { synced: true };
  }

  async pushAllVerifiedToFirestore() {
    const db = this.firebaseAdmin.getFirestore();
    if (!db) {
      return {
        synced: false,
        reason: 'FIREBASE_ADMIN_UNCONFIGURED',
        recruitments: 0,
        notices: 0,
        calendarEvents: 0,
        authorities: 0,
      };
    }

    const [recruitments, articles, events, authorities] = await Promise.all([
      this.prisma.recruitment.findMany({
        where: {
          deletedAt: null,
          verificationState: { in: [VerificationState.VERIFIED, VerificationState.PUBLISHED] },
        },
        select: { id: true },
        take: 300,
      }),
      this.prisma.newsArticle.findMany({
        where: {
          deletedAt: null,
          verificationState: { in: [VerificationState.VERIFIED, VerificationState.PUBLISHED] },
        },
        select: { id: true },
        take: 300,
      }),
      this.prisma.examEvent.findMany({
        where: {
          recruitment: {
            deletedAt: null,
            verificationState: { in: [VerificationState.VERIFIED, VerificationState.PUBLISHED] },
          },
        },
        include: { recruitment: { include: { authority: true, officialLinks: true } } },
        take: 200,
      }),
      this.prisma.recruitmentAuthority.findMany({ take: 200 }),
    ]);

    for (const r of recruitments) {
      await this.syncRecruitmentToFirestore(r.id);
    }
    for (const a of articles) {
      await this.syncNewsArticleToFirestore(a.id);
    }
    for (const ev of events) {
      await db.collection('exam_calendar_events').doc(ev.id).set(
        {
          id: ev.id,
          recruitmentId: ev.recruitmentId,
          recruitmentTitle: ev.recruitment.title,
          authorityCode: ev.recruitment.authority.code,
          authorityName: ev.recruitment.authority.name,
          eventType: ev.eventType,
          title: ev.title,
          startsAtIso: ev.startsAt.toISOString(),
          endsAtIso: ev.endsAt ? ev.endsAt.toISOString() : null,
          isCancelled: ev.isCancelled,
          revisionNumber: ev.recruitment.revisionNumber,
          officialUrl: ev.recruitment.officialLinks[0]?.url ?? null,
        },
        { merge: true },
      );
    }
    for (const auth of authorities) {
      await db.collection('authorities').doc(auth.code).set(
        {
          id: auth.id,
          code: auth.code,
          name: auth.name,
          category: auth.category,
          stateCode: auth.stateCode,
          officialWebsiteUrl: auth.officialWebsiteUrl,
        },
        { merge: true },
      );
    }

    await this.syncLiveRadarSnapshot();
    this.logger.log(
      `Synced verified data to Firestore: ${recruitments.length} recruitments, ${articles.length} notices, ${events.length} events, ${authorities.length} authorities.`,
    );

    return {
      synced: true,
      recruitments: recruitments.length,
      notices: articles.length,
      calendarEvents: events.length,
      authorities: authorities.length,
    };
  }
}

@ApiTags('Firebase Firestore Sync')
@ApiBearerAuth()
@UseGuards(FirebaseAuthGuard, AdminRbacGuard)
@Controller('firestore-sync')
export class FirestoreSyncController {
  constructor(private readonly syncService: FirestoreSyncService) {}

  @Get('status')
  @RequirePermissions('source:read')
  @ApiOperation({ summary: 'Check Firebase Cloud Firestore Admin sync status' })
  status() {
    return this.syncService.getStatus();
  }

  @Post('push-all')
  @RequirePermissions('recruitment:verify')
  @ApiOperation({ summary: 'Mirror all verified recruitments, notices, calendar events, authorities, and Live Radar into Firestore' })
  pushAll() {
    return this.syncService.pushAllVerifiedToFirestore();
  }
}

@Module({
  imports: [AuthModule, RadarModule],
  controllers: [FirestoreSyncController],
  providers: [FirestoreSyncService],
  exports: [FirestoreSyncService],
})
export class FirestoreSyncModule {}
