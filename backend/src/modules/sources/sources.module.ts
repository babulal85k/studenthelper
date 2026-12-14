import {
  BadRequestException,
  Body,
  Controller,
  Delete,
  Get,
  Injectable,
  Logger,
  Module,
  NotFoundException,
  Param,
  Patch,
  Post,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiProperty, ApiTags } from '@nestjs/swagger';
import {
  CollectorType,
  SourceHealthStatus,
  SourceRunStatus,
  VerificationState,
} from '@prisma/client';
import { Type } from 'class-transformer';
import {
  IsArray,
  IsBoolean,
  IsEnum,
  IsInt,
  IsOptional,
  IsString,
  IsUrl,
  Length,
  Max,
  Min,
} from 'class-validator';
import { createHash } from 'crypto';
import { PrismaService } from '../../prisma/prisma.service';
import { AuditModule, AuditService } from '../audit/audit.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  CurrentAdmin,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';

export interface IngestedNoticeDraft {
  referenceNumber: string;
  title: string;
  noticeUrl: string;
  publishedAt?: Date;
  stateCodes?: string[];
  rawSummary?: string;
}

export interface OfficialSourceAdapter {
  readonly adapterType: string;
  fetchDrafts(endpointUrl: string): Promise<IngestedNoticeDraft[]>;
}

export class RssAtomSourceAdapter implements OfficialSourceAdapter {
  readonly adapterType = 'RSS_ATOM';

  async fetchDrafts(endpointUrl: string): Promise<IngestedNoticeDraft[]> {
    validateOfficialHttpsUrl(endpointUrl);
    const xml = await fetchWithRetry(endpointUrl);
    return parseRssOrAtomXml(xml);
  }
}

export class OfficialJsonApiAdapter implements OfficialSourceAdapter {
  readonly adapterType = 'OFFICIAL_API';

  async fetchDrafts(endpointUrl: string): Promise<IngestedNoticeDraft[]> {
    validateOfficialHttpsUrl(endpointUrl);
    const raw = await fetchWithRetry(endpointUrl);
    const parsed = JSON.parse(raw) as unknown;
    const items = Array.isArray(parsed)
      ? parsed
      : (parsed as { items?: unknown[] })?.items ?? [];

    return items
      .filter((x): x is Record<string, unknown> => typeof x === 'object' && x !== null)
      .map((item) => ({
        referenceNumber: String(item.referenceNumber ?? item.id ?? ''),
        title: String(item.title ?? ''),
        noticeUrl: String(item.noticeUrl ?? item.url ?? endpointUrl),
        publishedAt: item.publishedAt ? new Date(String(item.publishedAt)) : undefined,
        stateCodes: Array.isArray(item.stateCodes)
          ? item.stateCodes.map(String)
          : undefined,
      }))
      .filter((d) => d.referenceNumber.length > 0 && d.title.length > 0);
  }
}

export function validateOfficialHttpsUrl(rawUrl: string): URL {
  let parsed: URL;
  try {
    parsed = new URL(rawUrl);
  } catch {
    throw new BadRequestException(`Invalid official source URL: ${rawUrl}`);
  }
  if (parsed.protocol !== 'https:') {
    throw new BadRequestException('Official source endpoints must use HTTPS.');
  }
  return parsed;
}

export function parseRssOrAtomXml(xml: string): IngestedNoticeDraft[] {
  const drafts: IngestedNoticeDraft[] = [];
  const itemRegex = /<(?:item|entry)\b[^>]*>([\s\S]*?)<\/(?:item|entry)>/gi;
  let match: RegExpExecArray | null;

  while ((match = itemRegex.exec(xml)) !== null) {
    const block = match[1];
    const title = extractXmlTag(block, 'title');
    const link = extractXmlTag(block, 'link') || extractAtomHref(block);
    const guid = extractXmlTag(block, 'guid') || extractXmlTag(block, 'id') || link;
    const pubDate = extractXmlTag(block, 'pubDate') || extractXmlTag(block, 'updated');

    if (title && link) {
      const refHash = createHash('sha256')
        .update(`${guid}|${title}`)
        .digest('hex')
        .slice(0, 12)
        .toUpperCase();
      drafts.push({
        referenceNumber: `SRC-${refHash}`,
        title: decodeXmlEntities(title),
        noticeUrl: link.trim(),
        publishedAt: pubDate ? new Date(pubDate) : undefined,
      });
    }
  }
  return drafts;
}

function extractXmlTag(block: string, tag: string): string | null {
  const regex = new RegExp(
    `<${tag}[^>]*>(?:<!\\[CDATA\\[)?([\\s\\S]*?)(?:\\]\\]>)?<\\/${tag}>`,
    'i',
  );
  const m = regex.exec(block);
  return m ? m[1].trim() : null;
}

function extractAtomHref(block: string): string | null {
  const m = /<link[^>]+href=["']([^"']+)["'][^>]*\/?>/i.exec(block);
  return m ? m[1].trim() : null;
}

function decodeXmlEntities(text: string): string {
  return text
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'");
}

async function fetchWithRetry(url: string, retries = 2): Promise<string> {
  let lastError: unknown;
  for (let attempt = 0; attempt <= retries; attempt++) {
    try {
      const controller = new AbortController();
      const timeout = setTimeout(() => controller.abort(), 10_000);
      const res = await fetch(url, {
        headers: { 'User-Agent': 'StudentHelper-OfficialSourceSync/1.0' },
        signal: controller.signal,
      });
      clearTimeout(timeout);
      if (!res.ok) {
        throw new Error(`HTTP ${res.status} from ${url}`);
      }
      return await res.text();
    } catch (err) {
      lastError = err;
      if (attempt < retries) {
        await new Promise((r) => setTimeout(r, 400 * (attempt + 1)));
      }
    }
  }
  throw lastError instanceof Error ? lastError : new Error('Source fetch failed');
}

export class RegisterSourceDto {
  @ApiProperty() @IsString() authorityCode!: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() @Length(2, 160) sourceName?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() @Length(2, 10) stateCode?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() @Length(2, 60) sourceCategory?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() @Length(2, 60) sourceType?: string;
  @ApiProperty() @IsString() adapterType!: string;
  @ApiProperty({ required: false, enum: CollectorType })
  @IsOptional()
  @IsEnum(CollectorType)
  collectorType?: CollectorType;
  @ApiProperty() @IsUrl({ protocols: ['https'], require_protocol: true }) endpointUrl!: string;
  @ApiProperty({ required: false, default: 30 })
  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(15)
  @Max(1440)
  collectionIntervalMinutes?: number;
  @ApiProperty({ required: false }) @IsOptional() @IsString() @Length(2, 120) accessPolicy?: string;
  @ApiProperty({ required: false, default: true }) @IsOptional() @IsBoolean() isActive?: boolean;
}

export class UpdateSourceDto {
  @ApiProperty({ required: false }) @IsOptional() @IsString() @Length(2, 160) sourceName?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() @Length(2, 10) stateCode?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() @Length(2, 60) sourceCategory?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() @Length(2, 60) sourceType?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsString() adapterType?: string;
  @ApiProperty({ required: false, enum: CollectorType })
  @IsOptional()
  @IsEnum(CollectorType)
  collectorType?: CollectorType;
  @ApiProperty({ required: false })
  @IsOptional()
  @IsUrl({ protocols: ['https'], require_protocol: true })
  endpointUrl?: string;
  @ApiProperty({ required: false })
  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(15)
  @Max(1440)
  collectionIntervalMinutes?: number;
  @ApiProperty({ required: false }) @IsOptional() @IsString() @Length(2, 120) accessPolicy?: string;
  @ApiProperty({ required: false }) @IsOptional() @IsBoolean() isActive?: boolean;
}

export class ManualNoticeUploadDto {
  @ApiProperty() @IsString() authorityCode!: string;
  @ApiProperty() @IsString() categorySlug!: string;
  @ApiProperty() @IsString() @Length(2, 100) referenceNumber!: string;
  @ApiProperty() @IsString() @Length(5, 300) title!: string;
  @ApiProperty() @IsUrl({ protocols: ['https'], require_protocol: true }) noticeUrl!: string;
  @ApiProperty({ required: false, type: [String] })
  @IsOptional()
  @IsArray()
  @IsString({ each: true })
  stateCodes?: string[];
}

export interface ListSourcesFilter {
  stateCode?: string;
  category?: string;
  collectorType?: CollectorType;
  healthStatus?: SourceHealthStatus;
  enabled?: boolean;
}

function inferCollectorType(adapterType: string): CollectorType {
  const normalized = adapterType.trim().toUpperCase();
  if (normalized === 'OFFICIAL_API') return CollectorType.OFFICIAL_API;
  if (normalized === 'RSS_ATOM' || normalized === 'RSS' || normalized.endsWith('_RSS')) {
    return CollectorType.RSS;
  }
  if (normalized === 'MANUAL_UPLOAD') return CollectorType.MANUAL_UPLOAD;
  if (normalized === 'AUTHORIZED_DOCUMENT_FEED') return CollectorType.AUTHORIZED_DOCUMENT_FEED;
  return CollectorType.AUTHORIZED_WEBSITE_MONITOR;
}

@Injectable()
export class SourcesService {
  private readonly logger = new Logger(SourcesService.name);
  private readonly adapters: Map<string, OfficialSourceAdapter>;

  constructor(
    private readonly prisma: PrismaService,
    @InjectOptionalAudit() private readonly auditService?: AuditService,
  ) {
    this.adapters = new Map<string, OfficialSourceAdapter>([
      ['RSS_ATOM', new RssAtomSourceAdapter()],
      ['PIB_RSS', new RssAtomSourceAdapter()],
      ['OFFICIAL_API', new OfficialJsonApiAdapter()],
    ]);
  }

  listSources(filter?: ListSourcesFilter) {
    return this.prisma.source.findMany({
      where: {
        ...(filter?.stateCode ? { stateCode: filter.stateCode.trim().toUpperCase() } : {}),
        ...(filter?.category ? { sourceCategory: filter.category.trim().toUpperCase() } : {}),
        ...(filter?.collectorType ? { collectorType: filter.collectorType } : {}),
        ...(filter?.healthStatus ? { healthStatus: filter.healthStatus } : {}),
        ...(filter?.enabled !== undefined ? { isActive: filter.enabled } : {}),
      },
      include: { authority: true },
      orderBy: [{ isActive: 'desc' }, { stateCode: 'asc' }, { sourceName: 'asc' }],
    });
  }

  listAdapters() {
    return this.prisma.sourceAdapter.findMany({
      orderBy: { displayName: 'asc' },
    });
  }

  async getSourceHealthSummary() {
    const [sources, recentRuns, unresolvedAlerts] = await Promise.all([
      this.prisma.source.findMany({
        include: { authority: { select: { code: true, name: true, stateCode: true } } },
      }),
      this.prisma.sourceRun.findMany({
        take: 100,
        orderBy: { startedAt: 'desc' },
        include: {
          source: {
            select: {
              id: true,
              sourceName: true,
              adapterType: true,
              authority: { select: { code: true, name: true } },
            },
          },
        },
      }),
      this.prisma.adminAlert.findMany({
        where: { isResolved: false },
        orderBy: { createdAt: 'desc' },
        take: 25,
      }),
    ]);

    const totalSources = sources.length;
    const activeSources = sources.filter((s) => s.isActive).length;
    const disabledSources = totalSources - activeSources;
    const healthySources = sources.filter((s) => s.healthStatus === SourceHealthStatus.HEALTHY).length;
    const degradedSources = sources.filter((s) => s.healthStatus === SourceHealthStatus.DEGRADED).length;
    const failingSources = sources.filter(
      (s) => s.healthStatus === SourceHealthStatus.FAILING || s.healthStatus === SourceHealthStatus.BLOCKED,
    ).length;

    const completedRuns = recentRuns.filter(
      (r) =>
        r.status === SourceRunStatus.SUCCESS ||
        r.status === SourceRunStatus.PARTIAL ||
        r.status === SourceRunStatus.FAILED ||
        r.status === SourceRunStatus.BLOCKED_ACCESS_POLICY,
    );
    const successfulRuns = completedRuns.filter(
      (r) => r.status === SourceRunStatus.SUCCESS || r.status === SourceRunStatus.PARTIAL,
    ).length;
    const collectionSuccessRate =
      completedRuns.length > 0 ? Math.round((successfulRuns / completedRuns.length) * 100) : null;

    return {
      totalSources,
      activeSources,
      disabledSources,
      healthySources,
      degradedSources,
      failingSources,
      collectionSuccessRate,
      recentRuns: recentRuns.slice(0, 20),
      unresolvedAlerts,
    };
  }

  async listSourceRuns(sourceId: string) {
    const exists = await this.prisma.source.findUnique({ where: { id: sourceId } });
    if (!exists) {
      throw new NotFoundException(`Source '${sourceId}' not found.`);
    }
    return this.prisma.sourceRun.findMany({
      where: { sourceId },
      orderBy: { startedAt: 'desc' },
      take: 30,
    });
  }

  async registerSource(dto: RegisterSourceDto, adminId?: string) {
    validateOfficialHttpsUrl(dto.endpointUrl);
    const authority = await this.prisma.recruitmentAuthority.findUnique({
      where: { code: dto.authorityCode.trim().toUpperCase() },
    });
    if (!authority) {
      throw new NotFoundException(`Authority '${dto.authorityCode}' not found.`);
    }

    const adapterType = dto.adapterType.trim().toUpperCase();
    const collectorType = dto.collectorType ?? inferCollectorType(adapterType);
    const isActive = dto.isActive ?? true;

    const created = await this.prisma.source.create({
      data: {
        authorityId: authority.id,
        sourceName: dto.sourceName?.trim() || `${authority.name} Official Source`,
        stateCode: (dto.stateCode ?? authority.stateCode).trim().toUpperCase(),
        sourceCategory: (dto.sourceCategory ?? authority.category).trim().toUpperCase(),
        sourceType: (dto.sourceType ?? 'OFFICIAL_PORTAL').trim().toUpperCase(),
        adapterType,
        collectorType,
        endpointUrl: dto.endpointUrl.trim(),
        collectionIntervalMinutes: dto.collectionIntervalMinutes ?? 30,
        accessPolicy: dto.accessPolicy?.trim() || 'PUBLIC_OFFICIAL_HTTPS_NO_BYPASS',
        isActive,
        healthStatus: isActive ? SourceHealthStatus.UNKNOWN : SourceHealthStatus.DISABLED,
      },
      include: { authority: true },
    });

    if (adminId && this.auditService) {
      await this.auditService.record({
        adminId,
        action: 'SOURCE_REGISTERED',
        entityType: 'SOURCE',
        entityId: created.id,
        metadata: {
          authorityCode: authority.code,
          collectorType: created.collectorType,
          endpointUrl: created.endpointUrl,
        },
      });
    }

    return created;
  }

  async updateSource(id: string, dto: UpdateSourceDto, adminId?: string) {
    const existing = await this.prisma.source.findUnique({ where: { id } });
    if (!existing) {
      throw new NotFoundException(`Source '${id}' not found.`);
    }
    if (dto.endpointUrl) {
      validateOfficialHttpsUrl(dto.endpointUrl);
    }

    const nextActive = dto.isActive ?? existing.isActive;
    const nextHealth =
      dto.isActive === false
        ? SourceHealthStatus.DISABLED
        : dto.isActive === true && existing.healthStatus === SourceHealthStatus.DISABLED
          ? SourceHealthStatus.UNKNOWN
          : existing.healthStatus;

    const updated = await this.prisma.source.update({
      where: { id },
      data: {
        ...(dto.sourceName !== undefined ? { sourceName: dto.sourceName.trim() } : {}),
        ...(dto.stateCode !== undefined ? { stateCode: dto.stateCode.trim().toUpperCase() } : {}),
        ...(dto.sourceCategory !== undefined
          ? { sourceCategory: dto.sourceCategory.trim().toUpperCase() }
          : {}),
        ...(dto.sourceType !== undefined
          ? { sourceType: dto.sourceType.trim().toUpperCase() }
          : {}),
        ...(dto.adapterType !== undefined
          ? { adapterType: dto.adapterType.trim().toUpperCase() }
          : {}),
        ...(dto.collectorType !== undefined ? { collectorType: dto.collectorType } : {}),
        ...(dto.endpointUrl !== undefined ? { endpointUrl: dto.endpointUrl.trim() } : {}),
        ...(dto.collectionIntervalMinutes !== undefined
          ? { collectionIntervalMinutes: dto.collectionIntervalMinutes }
          : {}),
        ...(dto.accessPolicy !== undefined ? { accessPolicy: dto.accessPolicy.trim() } : {}),
        isActive: nextActive,
        healthStatus: nextHealth,
      },
      include: { authority: true },
    });

    if (adminId && this.auditService) {
      await this.auditService.record({
        adminId,
        action: 'SOURCE_UPDATED',
        entityType: 'SOURCE',
        entityId: id,
        metadata: {
          isActive: updated.isActive,
          collectionIntervalMinutes: updated.collectionIntervalMinutes,
          collectorType: updated.collectorType,
        },
      });
    }

    return updated;
  }

  async deleteSource(id: string, adminId?: string) {
    const existing = await this.prisma.source.findUnique({ where: { id } });
    if (!existing) {
      throw new NotFoundException(`Source '${id}' not found.`);
    }
    await this.prisma.source.delete({ where: { id } });

    if (adminId && this.auditService) {
      await this.auditService.record({
        adminId,
        action: 'SOURCE_DELETED',
        entityType: 'SOURCE',
        entityId: id,
        metadata: { endpointUrl: existing.endpointUrl },
      });
    }

    return { deleted: true, id };
  }

  async ingestFromSource(sourceId: string) {
    const source = await this.prisma.source.findUnique({
      where: { id: sourceId },
      include: { authority: true },
    });
    if (!source || !source.isActive) {
      throw new NotFoundException(`Active source '${sourceId}' not found.`);
    }

    const adapter = this.adapters.get(source.adapterType);
    if (!adapter) {
      throw new BadRequestException(
        `Source adapter '${source.adapterType}' does not support automated feed polling.`,
      );
    }

    const now = new Date();
    try {
      const drafts = await adapter.fetchDrafts(source.endpointUrl);
      let createdCount = 0;

      const fallbackCategory =
        (await this.prisma.recruitmentCategory.findFirst({
          where: { slug: source.authority.category },
        })) ?? (await this.prisma.recruitmentCategory.findFirst({ where: { slug: 'OTHER' } }));

      if (!fallbackCategory) {
        throw new BadRequestException('Recruitment categories must be seeded before ingestion.');
      }

      for (const draft of drafts) {
        const created = await this.upsertExtractedDraft({
          authorityId: source.authorityId,
          categoryId: fallbackCategory.id,
          referenceNumber: draft.referenceNumber,
          title: draft.title,
          noticeUrl: draft.noticeUrl,
          stateCodes: draft.stateCodes ?? [source.authority.stateCode],
          initialState: VerificationState.EXTRACTED,
        });
        if (created) createdCount++;
      }

      await this.prisma.source.update({
        where: { id: source.id },
        data: {
          lastRunAt: now,
          lastCheckedAt: now,
          lastSuccessfulAt: now,
          ...(createdCount > 0 ? { lastDetectedUpdateAt: now } : {}),
          consecutiveFailures: 0,
          errorStatus: null,
          healthStatus: SourceHealthStatus.HEALTHY,
          lastStatus: `SUCCESS (${createdCount} new)`,
        },
      });

      return { sourceId: source.id, fetchedCount: drafts.length, createdCount };
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Ingestion failed';
      this.logger.warn(`Source ingestion failed for ${source.id}: ${message}`);
      const nextFailures = (source.consecutiveFailures ?? 0) + 1;
      await this.prisma.source.update({
        where: { id: source.id },
        data: {
          lastRunAt: now,
          lastCheckedAt: now,
          consecutiveFailures: nextFailures,
          errorStatus: message.slice(0, 240),
          healthStatus:
            nextFailures >= 3 ? SourceHealthStatus.FAILING : SourceHealthStatus.DEGRADED,
          lastStatus: `FAILED: ${message.slice(0, 180)}`,
        },
      });
      throw err;
    }
  }

  async submitManualNotice(dto: ManualNoticeUploadDto) {
    validateOfficialHttpsUrl(dto.noticeUrl);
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

    const created = await this.upsertExtractedDraft({
      authorityId: authority.id,
      categoryId: category.id,
      referenceNumber: dto.referenceNumber.trim(),
      title: dto.title.trim(),
      noticeUrl: dto.noticeUrl.trim(),
      stateCodes: dto.stateCodes?.length ? dto.stateCodes : [authority.stateCode],
      initialState: VerificationState.PENDING_REVIEW,
    });

    return {
      created,
      verificationState: VerificationState.PENDING_REVIEW,
    };
  }

  /**
   * Enforces the rule that ingested or uploaded recruitments NEVER enter directly as VERIFIED or PUBLISHED.
   */
  async upsertExtractedDraft(params: {
    authorityId: string;
    categoryId: string;
    referenceNumber: string;
    title: string;
    noticeUrl: string;
    stateCodes: string[];
    initialState: VerificationState;
  }): Promise<boolean> {
    if (
      params.initialState !== VerificationState.DRAFT &&
      params.initialState !== VerificationState.DISCOVERED &&
      params.initialState !== VerificationState.EXTRACTED &&
      params.initialState !== VerificationState.PENDING_REVIEW
    ) {
      throw new BadRequestException('Ingested records must enter the verification workflow.');
    }

    const existing = await this.prisma.recruitment.findUnique({
      where: {
        authorityId_referenceNumber: {
          authorityId: params.authorityId,
          referenceNumber: params.referenceNumber,
        },
      },
    });
    if (existing) {
      return false;
    }

    const sha256 = createHash('sha256')
      .update(`${params.authorityId}|${params.referenceNumber}|${params.noticeUrl}`)
      .digest('hex');

    await this.prisma.recruitment.create({
      data: {
        authorityId: params.authorityId,
        categoryId: params.categoryId,
        referenceNumber: params.referenceNumber,
        title: params.title,
        verificationState: params.initialState,
        states: {
          create: params.stateCodes.map((code) => ({ stateCode: code.toUpperCase() })),
        },
        officialLinks: {
          create: {
            linkType: 'NOTIFICATION',
            label: 'Official Notification',
            url: params.noticeUrl,
          },
        },
        officialNotices: {
          create: {
            title: params.title,
            noticeUrl: params.noticeUrl,
            sha256Hash: sha256,
            retrievedAt: new Date(),
          },
        },
      },
    });

    return true;
  }
}

function InjectOptionalAudit(): ParameterDecorator {
  return (target, propertyKey, parameterIndex) => {
    // Allow optional injection in NestJS DI and direct unit test instantiation
    const { Optional } = require('@nestjs/common') as typeof import('@nestjs/common');
    Optional()(target, propertyKey, parameterIndex);
  };
}

@ApiTags('Sources')
@ApiBearerAuth()
@UseGuards(FirebaseAuthGuard, AdminRbacGuard)
@Controller({ path: 'sources', version: '1' })
export class SourcesController {
  constructor(private readonly sourcesService: SourcesService) {}

  @Get()
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'List registered official government sources with optional filters' })
  list(
    @Query('state') stateCode?: string,
    @Query('category') category?: string,
    @Query('collectorType') collectorType?: CollectorType,
    @Query('healthStatus') healthStatus?: SourceHealthStatus,
    @Query('enabled') enabled?: string,
  ) {
    return this.sourcesService.listSources({
      stateCode,
      category,
      collectorType,
      healthStatus,
      enabled: enabled === undefined ? undefined : enabled === 'true',
    });
  }

  @Get('health')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'Get real-time source registry health, recent runs, and unresolved alerts' })
  health() {
    return this.sourcesService.getSourceHealthSummary();
  }

  @Get('adapters')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'List available collector adapter definitions' })
  adapters() {
    return this.sourcesService.listAdapters();
  }

  @Get(':id/runs')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'List recent collection run logs for a source' })
  runs(@Param('id') id: string) {
    return this.sourcesService.listSourceRuns(id);
  }

  @Post()
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'Register a new configurable official government source' })
  register(@Body() dto: RegisterSourceDto, @CurrentAdmin() admin: AuthenticatedAdmin) {
    return this.sourcesService.registerSource(dto, admin.id);
  }

  @Patch(':id')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'Update source URL, schedule, collector type, or enable/disable status' })
  update(
    @Param('id') id: string,
    @Body() dto: UpdateSourceDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.sourcesService.updateSource(id, dto, admin.id);
  }

  @Delete(':id')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'Remove a registered source from the Source Registry' })
  remove(@Param('id') id: string, @CurrentAdmin() admin: AuthenticatedAdmin) {
    return this.sourcesService.deleteSource(id, admin.id);
  }

  @Post(':id/ingest')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'Run compliant feed ingestion into verification queue' })
  ingest(@Param('id') id: string) {
    return this.sourcesService.ingestFromSource(id);
  }

  @Post('manual-upload')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'Submit an official notice manually into PENDING_REVIEW' })
  manualUpload(@Body() dto: ManualNoticeUploadDto) {
    return this.sourcesService.submitManualNotice(dto);
  }
}

@Module({
  imports: [AuditModule],
  controllers: [SourcesController],
  providers: [SourcesService],
  exports: [SourcesService],
})
export class SourcesModule {}
