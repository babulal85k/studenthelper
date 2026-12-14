import {
  BadRequestException,
  Body,
  Controller,
  Get,
  Injectable,
  Module,
  Post,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiQuery, ApiTags } from '@nestjs/swagger';
import { IsIn, IsISO8601, IsString } from 'class-validator';
import { PrismaService } from '../../prisma/prisma.service';
import { AuditModule, AuditService } from '../audit/audit.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  CurrentAdmin,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';

export const FORBIDDEN_AD_PLACEMENT_TOKENS = [
  'photo',
  'signature',
  'scanner',
  'scan',
  'pdf',
  'export',
  'vault',
  'download',
  'official_notice',
] as const;

export const ALLOWED_AD_PLACEMENTS = [
  'HOME_FEED_NATIVE',
  'JOBS_FEED_NATIVE',
  'NEWS_FEED_NATIVE',
  'WEB_JOBS_SIDEBAR',
  'WEB_HOME_SPONSORED',
] as const;

export function isForbiddenAdPlacement(placementKey: string): boolean {
  const lower = placementKey.trim().toLowerCase();
  return FORBIDDEN_AD_PLACEMENT_TOKENS.some((tok) => lower.includes(tok));
}

export class CreateAdCampaignDto {
  @IsString()
  name!: string;

  @IsIn(['ANDROID', 'WEB'])
  platform!: 'ANDROID' | 'WEB';

  @IsISO8601()
  startsAtIso!: string;

  @IsISO8601()
  endsAtIso!: string;
}

@Injectable()
export class AdvertisingService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly auditService: AuditService,
  ) {}

  async getPublicConfig(platform?: string) {
    const normalizedPlatform = platform?.toUpperCase() === 'WEB' ? 'WEB' : 'ANDROID';
    const [settings, activeCampaigns] = await Promise.all([
      this.prisma.advertisementSetting.findMany({
        where: { platform: { equals: normalizedPlatform, mode: 'insensitive' } },
        orderBy: { placementKey: 'asc' },
      }),
      this.prisma.advertisementCampaign.count({
        where: {
          platform: { equals: normalizedPlatform, mode: 'insensitive' },
          status: 'ACTIVE',
          startsAt: { lte: new Date() },
          endsAt: { gte: new Date() },
        },
      }),
    ]);

    // Defense-in-depth: never return any tool/export/official-notice placement as enabled
    const safePlacements = settings
      .filter((s) => !isForbiddenAdPlacement(s.placementKey))
      .map((s) => ({
        placementKey: s.placementKey,
        enabled: s.enabled,
        testMode: s.testMode,
        frequencyCapPerHour: Math.max(1, s.frequencyCapHr),
      }));

    return {
      platform: normalizedPlatform,
      globalEnabled: safePlacements.some((p) => p.enabled),
      testMode: safePlacements.length === 0 ? true : safePlacements.every((p) => p.testMode),
      activeCampaigns,
      blockedToolSurfaces: [
        'PHOTO_STUDIO',
        'SIGNATURE_STUDIO',
        'DOCUMENT_SCANNER',
        'PDF_WORKSTATION',
        'FILE_EXPORT',
        'DOCUMENT_VAULT',
      ],
      placements: safePlacements,
    };
  }

  async createCampaign(dto: CreateAdCampaignDto, adminId: string) {
    const startsAt = new Date(dto.startsAtIso);
    const endsAt = new Date(dto.endsAtIso);
    if (endsAt <= startsAt) {
      throw new BadRequestException('Campaign endsAtIso must be after startsAtIso.');
    }

    const created = await this.prisma.advertisementCampaign.create({
      data: {
        name: dto.name.trim(),
        platform: dto.platform,
        status: 'ACTIVE',
        startsAt,
        endsAt,
      },
    });

    await this.auditService.record({
      adminId,
      action: 'CREATE_AD_CAMPAIGN',
      entityType: 'ADVERTISEMENT_CAMPAIGN',
      entityId: created.id,
      metadata: { platform: dto.platform, name: created.name },
    });

    return created;
  }
}

@ApiTags('Advertising')
@Controller('advertising')
export class AdvertisingController {
  constructor(private readonly service: AdvertisingService) {}

  @Get('config')
  @ApiOperation({
    summary: 'Get centralized ad placement config (strictly excluding document tool and export surfaces)',
  })
  @ApiQuery({ name: 'platform', required: false, enum: ['ANDROID', 'WEB'] })
  getConfig(@Query('platform') platform?: string) {
    return this.service.getPublicConfig(platform);
  }

  @Post('campaigns')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('ads:manage')
  @ApiOperation({ summary: 'Create an advertising campaign (Admin RBAC protected)' })
  createCampaign(
    @Body() dto: CreateAdCampaignDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.service.createCampaign(dto, admin.id);
  }
}

@Module({
  imports: [AuditModule],
  controllers: [AdvertisingController],
  providers: [AdvertisingService],
  exports: [AdvertisingService],
})
export class AdvertisingModule {}
