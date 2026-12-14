import {
  BadRequestException,
  Body,
  Controller,
  Get,
  Injectable,
  Module,
  NotFoundException,
  Param,
  Patch,
  Post,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiProperty, ApiTags } from '@nestjs/swagger';
import { VerificationState } from '@prisma/client';
import { Type } from 'class-transformer';
import {
  IsArray,
  IsBoolean,
  IsInt,
  IsOptional,
  IsString,
  IsUrl,
  Length,
  Max,
  Min,
} from 'class-validator';
import { PrismaService } from '../../prisma/prisma.service';
import { AuditModule, AuditService } from '../audit/audit.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  CurrentAdmin,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';

export class CreateRecruitmentDraftDto {
  @ApiProperty() @IsString() authorityCode!: string;
  @ApiProperty() @IsString() categorySlug!: string;
  @ApiProperty() @IsString() @Length(2, 100) referenceNumber!: string;
  @ApiProperty() @IsString() @Length(5, 300) title!: string;
  @ApiProperty({ type: [String] }) @IsArray() @IsString({ each: true }) stateCodes!: string[];
  @ApiProperty({ required: false }) @IsOptional() @IsString() salarySummary?: string;
  @ApiProperty({ required: false }) @IsOptional() @Type(() => Number) @IsInt() @Min(0) vacancyCount?: number;
  @ApiProperty({ required: false }) @IsOptional() @IsString() openingDateIso?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() closingDateIso?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() examDateIso?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsUrl({ protocols: ['https'], require_protocol: true }) officialNotificationUrl?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsUrl({ protocols: ['https'], require_protocol: true }) officialApplicationUrl?: string;
}

export class UpdateRecruitmentDraftDto {
  @ApiProperty({ required: false }) @IsOptional() @IsString() @Length(5, 300) title?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() salarySummary?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() revisionNote?: string;
}

export class CreateNewsDraftDto {
  @ApiProperty() @IsString() categorySlug!: string;
  @ApiProperty() @IsString() sourceName!: string;
  @ApiProperty() @IsUrl({ protocols: ['https'], require_protocol: true }) sourceUrl!: string;
  @ApiProperty() @IsString() @Length(5, 300) title!: string;
  @ApiProperty() @IsString() @Length(10, 2000) summary!: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() stateCode?: string;
  @ApiProperty() @IsString() publishedAtIso!: string;
}

export class UpdateAdSettingDto {
  @ApiProperty() @IsBoolean() enabled!: boolean;
  @ApiProperty() @IsBoolean() testMode!: boolean;
  @ApiProperty() @Type(() => Number) @IsInt() @Min(1) @Max(24) frequencyCapHr!: number;
}

export class UpdateFeatureFlagDto {
  @ApiProperty() @IsBoolean() enabled!: boolean;
  @ApiProperty({ required: false }) @IsOptional() @IsString() description?: string;
}

export class UpdateTicketStatusDto {
  @ApiProperty() @IsString() status!: string;
}

@Injectable()
export class AdminService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly auditService: AuditService,
  ) {}

  async getOverview() {
    const [
      statusCounts,
      authorityCount,
      totalRegisteredSources,
      activeSourceCount,
      failedSourcesCount,
      recentRuns,
      newsCount,
      publishedNewsCount,
      resultsCount,
      admitCardsCount,
      failedExtractionJobsCount,
      notificationFailuresCount,
      unresolvedAlertsCount,
      openTickets,
      recentAuditLogs,
    ] = await Promise.all([
      this.prisma.recruitment.groupBy({
        by: ['verificationState'],
        where: { deletedAt: null },
        _count: { _all: true },
      }),
      this.prisma.recruitmentAuthority.count({ where: { isActive: true } }),
      this.prisma.source.count(),
      this.prisma.source.count({ where: { isActive: true } }),
      this.prisma.source.count({
        where: { healthStatus: { in: ['FAILING', 'BLOCKED'] } },
      }),
      this.prisma.sourceRun.findMany({
        take: 100,
        orderBy: { startedAt: 'desc' },
        select: { status: true },
      }),
      this.prisma.newsArticle.count({ where: { deletedAt: null } }),
      this.prisma.newsArticle.count({
        where: { deletedAt: null, verificationState: VerificationState.PUBLISHED },
      }),
      this.prisma.result.count(),
      this.prisma.examEvent.count({ where: { eventType: 'ADMIT_CARD' } }),
      this.prisma.sourceDocument.count({ where: { extractionStatus: 'FAILED' } }),
      this.prisma.notificationDispatch.count({ where: { failureCount: { gt: 0 } } }),
      this.prisma.adminAlert.count({ where: { isResolved: false } }),
      this.prisma.supportTicket.count({ where: { status: 'OPEN' } }),
      this.prisma.adminAuditLog.findMany({
        take: 10,
        orderBy: { createdAt: 'desc' },
        include: { admin: { select: { displayName: true, email: true } } },
      }),
    ]);

    const byState: Record<string, number> = {};
    for (const row of statusCounts) {
      byState[row.verificationState] = row._count._all;
    }

    const finishedRuns = recentRuns.filter((r) => r.status !== 'RUNNING' && r.status !== 'SKIPPED_LOCKED');
    const successfulRuns = finishedRuns.filter(
      (r) => r.status === 'SUCCESS' || r.status === 'PARTIAL',
    ).length;
    const collectionSuccessRate =
      finishedRuns.length > 0 ? Math.round((successfulRuns / finishedRuns.length) * 100) : null;

    return {
      recruitmentsByState: byState,
      newlyDiscoveredNoticesCount: byState[VerificationState.DISCOVERED] ?? 0,
      pendingReviewCount:
        (byState[VerificationState.EXTRACTED] ?? 0) +
        (byState[VerificationState.PENDING_REVIEW] ?? 0),
      publishedCount: byState[VerificationState.PUBLISHED] ?? 0,
      authorityCount,
      totalRegisteredSources,
      activeSourceCount,
      failedSourcesCount,
      collectionSuccessRate,
      newsCount,
      publishedNewsCount,
      resultsCount,
      admitCardsCount,
      failedExtractionJobsCount,
      notificationFailuresCount,
      unresolvedAlertsCount,
      openTickets,
      recentAuditLogs,
    };
  }

  async listAllRecruitments(stateFilter?: VerificationState, q?: string) {
    return this.prisma.recruitment.findMany({
      where: {
        deletedAt: null,
        ...(stateFilter ? { verificationState: stateFilter } : {}),
        ...(q?.trim()
          ? {
              OR: [
                { title: { contains: q.trim(), mode: 'insensitive' } },
                { referenceNumber: { contains: q.trim(), mode: 'insensitive' } },
              ],
            }
          : {}),
      },
      include: {
        authority: true,
        category: true,
        states: true,
        dates: true,
        vacancyTotals: true,
        officialLinks: true,
      },
      orderBy: { updatedAt: 'desc' },
      take: 100,
    });
  }

  async createRecruitmentDraft(dto: CreateRecruitmentDraftDto, admin: AuthenticatedAdmin) {
    const authority = await this.prisma.recruitmentAuthority.findUnique({
      where: { code: dto.authorityCode.trim().toUpperCase() },
    });
    if (!authority) {
      throw new NotFoundException(`Authority '${dto.authorityCode}' not found.`);
    }
    const category = await this.prisma.recruitmentCategory.findUnique({
      where: { slug: dto.categorySlug.trim().toUpperCase() },
    });
    if (!category) {
      throw new NotFoundException(`Category '${dto.categorySlug}' not found.`);
    }

    const datesToCreate: Array<{ dateType: string; eventDate: Date }> = [];
    if (dto.openingDateIso) {
      datesToCreate.push({ dateType: 'OPENING', eventDate: new Date(dto.openingDateIso) });
    }
    if (dto.closingDateIso) {
      datesToCreate.push({ dateType: 'CLOSING', eventDate: new Date(dto.closingDateIso) });
    }
    if (dto.examDateIso) {
      datesToCreate.push({ dateType: 'EXAM', eventDate: new Date(dto.examDateIso) });
    }

    const linksToCreate: Array<{ linkType: string; label: string; url: string }> = [];
    if (dto.officialNotificationUrl) {
      linksToCreate.push({
        linkType: 'NOTIFICATION',
        label: 'Official Notification',
        url: dto.officialNotificationUrl,
      });
    }
    if (dto.officialApplicationUrl) {
      linksToCreate.push({
        linkType: 'APPLICATION',
        label: 'Official Application Portal',
        url: dto.officialApplicationUrl,
      });
    }

    const created = await this.prisma.recruitment.create({
      data: {
        authorityId: authority.id,
        categoryId: category.id,
        referenceNumber: dto.referenceNumber.trim(),
        title: dto.title.trim(),
        salarySummary: dto.salarySummary?.trim() ?? null,
        verificationState: VerificationState.DRAFT,
        states: {
          create: (dto.stateCodes.length ? dto.stateCodes : [authority.stateCode]).map((code) => ({
            stateCode: code.trim().toUpperCase(),
          })),
        },
        ...(dto.vacancyCount !== undefined
          ? {
              vacancyTotals: {
                create: { postName: 'Total Vacancies', totalCount: dto.vacancyCount },
              },
            }
          : {}),
        ...(datesToCreate.length ? { dates: { create: datesToCreate } } : {}),
        ...(linksToCreate.length ? { officialLinks: { create: linksToCreate } } : {}),
      },
      include: { authority: true, category: true, states: true },
    });

    await this.auditService.record({
      adminId: admin.id,
      action: 'RECRUITMENT_DRAFT_CREATED',
      entityType: 'RECRUITMENT',
      entityId: created.id,
      metadata: { referenceNumber: created.referenceNumber, authority: authority.code },
    });

    return created;
  }

  async updateRecruitmentDraft(
    id: string,
    dto: UpdateRecruitmentDraftDto,
    admin: AuthenticatedAdmin,
  ) {
    const existing = await this.prisma.recruitment.findUnique({ where: { id } });
    if (!existing) {
      throw new NotFoundException(`Recruitment '${id}' not found.`);
    }
    if (existing.verificationState === VerificationState.ARCHIVED) {
      throw new BadRequestException('Archived recruitments cannot be edited directly.');
    }

    const requiresReVerification = existing.verificationState === VerificationState.PUBLISHED;
    const nextRevision = requiresReVerification
      ? existing.revisionNumber + 1
      : existing.revisionNumber;

    const updated = await this.prisma.$transaction(async (tx) => {
      const saved = await tx.recruitment.update({
        where: { id },
        data: {
          ...(dto.title ? { title: dto.title.trim() } : {}),
          ...(dto.salarySummary !== undefined ? { salarySummary: dto.salarySummary } : {}),
          revisionNumber: nextRevision,
          ...(requiresReVerification
            ? { verificationState: VerificationState.PENDING_REVIEW }
            : {}),
        },
      });

      await tx.contentRevision.create({
        data: {
          entityType: 'RECRUITMENT',
          entityId: id,
          revision: nextRevision,
          diffJson: {
            title: dto.title ?? null,
            salarySummary: dto.salarySummary ?? null,
            revisionNote: dto.revisionNote ?? null,
          },
          createdBy: admin.id,
        },
      });

      return saved;
    });

    await this.auditService.record({
      adminId: admin.id,
      action: 'RECRUITMENT_UPDATED',
      entityType: 'RECRUITMENT',
      entityId: id,
      metadata: { revisionNumber: nextRevision, requiresReVerification },
    });

    return updated;
  }

  async getVerificationQueue() {
    return this.prisma.recruitment.findMany({
      where: {
        deletedAt: null,
        verificationState: {
          in: [VerificationState.DRAFT, VerificationState.EXTRACTED, VerificationState.PENDING_REVIEW],
        },
      },
      include: {
        authority: true,
        category: true,
        officialLinks: true,
        officialNotices: true,
        verificationLogs: {
          orderBy: { createdAt: 'desc' },
          take: 5,
          include: { actorAdmin: { select: { displayName: true, email: true } } },
        },
      },
      orderBy: { updatedAt: 'asc' },
    });
  }

  async listNewsCms() {
    return this.prisma.newsArticle.findMany({
      where: { deletedAt: null },
      include: { category: true, source: true },
      orderBy: { publishedAt: 'desc' },
      take: 100,
    });
  }

  async createNewsDraft(dto: CreateNewsDraftDto, admin: AuthenticatedAdmin) {
    const category = await this.prisma.newsCategory.findUnique({
      where: { slug: dto.categorySlug.trim().toUpperCase() },
    });
    if (!category) {
      throw new NotFoundException(`News category '${dto.categorySlug}' not found.`);
    }

    const source =
      (await this.prisma.newsSource.findFirst({ where: { officialUrl: dto.sourceUrl.trim() } })) ??
      (await this.prisma.newsSource.create({
        data: { name: dto.sourceName.trim(), officialUrl: dto.sourceUrl.trim() },
      }));

    const article = await this.prisma.newsArticle.create({
      data: {
        categoryId: category.id,
        sourceId: source.id,
        title: dto.title.trim(),
        summary: dto.summary.trim(),
        sourceUrl: dto.sourceUrl.trim(),
        stateCode: (dto.stateCode ?? 'IN').trim().toUpperCase(),
        publishedAt: new Date(dto.publishedAtIso),
        retrievedAt: new Date(),
        verificationState: VerificationState.PENDING_REVIEW,
      },
      include: { category: true, source: true },
    });

    await this.auditService.record({
      adminId: admin.id,
      action: 'NEWS_ARTICLE_CREATED',
      entityType: 'NEWS_ARTICLE',
      entityId: article.id,
    });

    return article;
  }

  listAuditLogs(limit = 50) {
    return this.prisma.adminAuditLog.findMany({
      take: Math.min(200, Math.max(1, limit)),
      orderBy: { createdAt: 'desc' },
      include: { admin: { select: { id: true, displayName: true, email: true } } },
    });
  }

  listUsers() {
    return this.prisma.user.findMany({
      where: { deletedAt: null },
      select: {
        id: true,
        email: true,
        isActive: true,
        createdAt: true,
        profile: { select: { fullName: true, domicileStateCode: true, preferredLangCode: true } },
      },
      orderBy: { createdAt: 'desc' },
      take: 100,
    });
  }

  listSupportTickets() {
    return this.prisma.supportTicket.findMany({
      orderBy: { createdAt: 'desc' },
      take: 100,
    });
  }

  async updateSupportTicket(id: string, status: string, admin: AuthenticatedAdmin) {
    const updated = await this.prisma.supportTicket.update({
      where: { id },
      data: { status: status.trim().toUpperCase() },
    });
    await this.auditService.record({
      adminId: admin.id,
      action: 'SUPPORT_TICKET_UPDATED',
      entityType: 'SUPPORT_TICKET',
      entityId: id,
      metadata: { status: updated.status },
    });
    return updated;
  }

  listAdSettings() {
    return this.prisma.advertisementSetting.findMany({ orderBy: { placementKey: 'asc' } });
  }

  async upsertAdSetting(placementKey: string, dto: UpdateAdSettingDto, admin: AuthenticatedAdmin) {
    const forbiddenKeywords = ['photo', 'signature', 'scanner', 'pdf', 'export'];
    if (forbiddenKeywords.some((k) => placementKey.toLowerCase().includes(k)) && dto.enabled) {
      throw new BadRequestException(
        'Policy violation: Advertisements cannot be enabled inside photo, scanner, PDF, or export flows.',
      );
    }

    const saved = await this.prisma.advertisementSetting.upsert({
      where: { placementKey },
      update: {
        enabled: dto.enabled,
        testMode: dto.testMode,
        frequencyCapHr: dto.frequencyCapHr,
      },
      create: {
        platform: placementKey.startsWith('web_') ? 'WEB' : 'ANDROID',
        placementKey,
        enabled: dto.enabled,
        testMode: dto.testMode,
        frequencyCapHr: dto.frequencyCapHr,
      },
    });
    await this.auditService.record({
      adminId: admin.id,
      action: 'AD_SETTING_UPDATED',
      entityType: 'ADVERTISEMENT_SETTING',
      entityId: saved.id,
      metadata: { placementKey, enabled: dto.enabled, testMode: dto.testMode },
    });
    return saved;
  }

  listFeatureFlags() {
    return this.prisma.featureFlag.findMany({ orderBy: { key: 'asc' } });
  }

  async upsertFeatureFlag(key: string, dto: UpdateFeatureFlagDto, admin: AuthenticatedAdmin) {
    const saved = await this.prisma.featureFlag.upsert({
      where: { key },
      update: { enabled: dto.enabled, description: dto.description },
      create: { key, enabled: dto.enabled, description: dto.description },
    });
    await this.auditService.record({
      adminId: admin.id,
      action: 'FEATURE_FLAG_UPDATED',
      entityType: 'FEATURE_FLAG',
      entityId: key,
      metadata: { enabled: dto.enabled },
    });
    return saved;
  }
}

@ApiTags('Admin CMS')
@ApiBearerAuth()
@UseGuards(FirebaseAuthGuard, AdminRbacGuard)
@Controller({ path: 'admin', version: '1' })
export class AdminController {
  constructor(private readonly adminService: AdminService) {}

  @Get('me')
  @ApiOperation({ summary: 'Return authenticated admin user, role, and granted permissions' })
  me(@CurrentAdmin() admin: AuthenticatedAdmin) {
    return admin;
  }

  @Get('overview')
  @ApiOperation({ summary: 'Admin overview metrics across verification pipeline and modules' })
  overview() {
    return this.adminService.getOverview();
  }

  @Get('recruitments')
  @RequirePermissions('recruitment:read')
  @ApiOperation({ summary: 'List recruitments across all verification states' })
  listRecruitments(
    @Query('state') state?: VerificationState,
    @Query('q') q?: string,
  ) {
    return this.adminService.listAllRecruitments(state, q);
  }

  @Post('recruitments')
  @RequirePermissions('recruitment:write')
  @ApiOperation({ summary: 'Create a new recruitment draft (enters strictly as DRAFT)' })
  createRecruitment(
    @Body() dto: CreateRecruitmentDraftDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.adminService.createRecruitmentDraft(dto, admin);
  }

  @Patch('recruitments/:id')
  @RequirePermissions('recruitment:write')
  @ApiOperation({ summary: 'Update a recruitment draft or open a new revision for review' })
  updateRecruitment(
    @Param('id') id: string,
    @Body() dto: UpdateRecruitmentDraftDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.adminService.updateRecruitmentDraft(id, dto, admin);
  }

  @Get('verification-queue')
  @RequirePermissions('recruitment:verify')
  @ApiOperation({ summary: 'List DRAFT, EXTRACTED, and PENDING_REVIEW recruitments awaiting review' })
  verificationQueue() {
    return this.adminService.getVerificationQueue();
  }

  @Get('news')
  @RequirePermissions('news:read')
  listNews() {
    return this.adminService.listNewsCms();
  }

  @Post('news')
  @RequirePermissions('news:write')
  createNews(@Body() dto: CreateNewsDraftDto, @CurrentAdmin() admin: AuthenticatedAdmin) {
    return this.adminService.createNewsDraft(dto, admin);
  }

  @Get('audit-logs')
  @RequirePermissions('audit:read')
  listAuditLogs(@Query('limit') limit?: string) {
    return this.adminService.listAuditLogs(limit ? Number(limit) : 50);
  }

  @Get('users')
  @RequirePermissions('user:read')
  listUsers() {
    return this.adminService.listUsers();
  }

  @Get('support-tickets')
  @RequirePermissions('ticket:read')
  listSupportTickets() {
    return this.adminService.listSupportTickets();
  }

  @Patch('support-tickets/:id')
  @RequirePermissions('ticket:reply')
  updateSupportTicket(
    @Param('id') id: string,
    @Body() dto: UpdateTicketStatusDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.adminService.updateSupportTicket(id, dto.status, admin);
  }

  @Get('ad-settings')
  @RequirePermissions('analytics:read')
  listAdSettings() {
    return this.adminService.listAdSettings();
  }

  @Patch('ad-settings/:placementKey')
  @RequirePermissions('*')
  updateAdSetting(
    @Param('placementKey') placementKey: string,
    @Body() dto: UpdateAdSettingDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.adminService.upsertAdSetting(placementKey, dto, admin);
  }

  @Get('feature-flags')
  @RequirePermissions('analytics:read')
  listFeatureFlags() {
    return this.adminService.listFeatureFlags();
  }

  @Patch('feature-flags/:key')
  @RequirePermissions('*')
  updateFeatureFlag(
    @Param('key') key: string,
    @Body() dto: UpdateFeatureFlagDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.adminService.upsertFeatureFlag(key, dto, admin);
  }
}

@Module({
  imports: [AuditModule],
  controllers: [AdminController],
  providers: [AdminService],
  exports: [AdminService],
})
export class AdminModule {}
