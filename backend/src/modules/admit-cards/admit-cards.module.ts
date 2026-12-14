import {
  Body,
  Controller,
  Get,
  Injectable,
  Module,
  NotFoundException,
  Optional,
  Param,
  Patch,
  Post,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiProperty, ApiPropertyOptional, ApiQuery, ApiTags } from '@nestjs/swagger';
import { VerificationState } from '@prisma/client';
import { IsDateString, IsEnum, IsOptional, IsString, IsUrl, Length } from 'class-validator';
import { PrismaService } from '../../prisma/prisma.service';
import { AuditModule, AuditService } from '../audit/audit.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  CurrentAdmin,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';

export class CreateAdmitCardDto {
  @ApiProperty()
  @IsString()
  @Length(4, 240)
  title!: string;

  @ApiProperty()
  @IsString()
  @Length(4, 400)
  summary!: string;

  @ApiProperty()
  @IsString()
  @Length(2, 120)
  authorityName!: string;

  @ApiProperty()
  @IsUrl({ protocols: ['https'], require_protocol: true })
  officialUrl!: string;

  @ApiPropertyOptional({ default: 'IN' })
  @IsOptional()
  @IsString()
  stateCode?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsDateString()
  publishedAtIso?: string;
}

export class VerifyAdmitCardDto {
  @ApiProperty({ enum: VerificationState })
  @IsEnum(VerificationState)
  targetState!: VerificationState;
}

@Injectable()
export class AdmitCardsService {
  constructor(
    private readonly prisma: PrismaService,
    @Optional() private readonly auditService?: AuditService,
  ) {}

  async listAdmitCards(params: {
    state?: string;
    page?: number;
    pageSize?: number;
    includeUnverified?: boolean;
  }) {
    const page = Math.max(1, Number(params.page) || 1);
    const pageSize = Math.min(50, Math.max(1, Number(params.pageSize) || 20));
    const where = {
      deletedAt: null,
      ...(params.includeUnverified
        ? {}
        : { verificationState: { in: ['VERIFIED' as const, 'PUBLISHED' as const] } }),
      category: {
        slug: { in: ['admit_card', 'admit-card'], mode: 'insensitive' as const },
      },
      ...(params.state && params.state.toUpperCase() !== 'IN'
        ? { stateCode: { in: ['IN', params.state.toUpperCase()] } }
        : {}),
    };

    const [rows, totalCount] = await Promise.all([
      this.prisma.newsArticle.findMany({
        where,
        include: { source: true },
        orderBy: { publishedAt: 'desc' },
        skip: (page - 1) * pageSize,
        take: pageSize,
      }),
      this.prisma.newsArticle.count({ where }),
    ]);

    return {
      items: rows.map((r) => ({
        id: r.id,
        title: r.title,
        summary: r.summary,
        authorityName: r.source.name,
        stateCode: r.stateCode,
        officialUrl: r.sourceUrl,
        publishedAtIso: r.publishedAt.toISOString(),
        retrievedAtIso: r.retrievedAt.toISOString(),
        verificationStatus: r.verificationState,
        revisionNumber: r.revisionNumber,
      })),
      page,
      pageSize,
      totalCount,
    };
  }

  async createAdmitCard(dto: CreateAdmitCardDto, adminId: string) {
    const now = new Date();
    const created = await this.prisma.$transaction(async (tx) => {
      const category = await tx.newsCategory.upsert({
        where: { slug: 'admit_card' },
        update: {},
        create: { slug: 'admit_card', name: 'Admit Cards' },
      });

      const existingSource = await tx.newsSource.findFirst({
        where: { name: dto.authorityName.trim() },
      });
      const source =
        existingSource ??
        (await tx.newsSource.create({
          data: { name: dto.authorityName.trim(), officialUrl: dto.officialUrl.trim() },
        }));

      return tx.newsArticle.create({
        data: {
          categoryId: category.id,
          sourceId: source.id,
          title: dto.title.trim(),
          summary: dto.summary.trim(),
          sourceUrl: dto.officialUrl.trim(),
          stateCode: (dto.stateCode?.trim() || 'IN').toUpperCase(),
          publishedAt: dto.publishedAtIso ? new Date(dto.publishedAtIso) : now,
          retrievedAt: now,
          verificationState: VerificationState.PENDING_REVIEW,
          revisionNumber: 1,
        },
      });
    });

    await this.auditService?.record({
      adminId,
      action: 'ADMIT_CARD_DRAFT_CREATED',
      entityType: 'AdmitCard',
      entityId: created.id,
      metadata: { authorityName: dto.authorityName, title: created.title },
    });

    return created;
  }

  async verifyAdmitCard(id: string, targetState: VerificationState, adminId: string) {
    const existing = await this.prisma.newsArticle.findUnique({ where: { id } });
    if (!existing) {
      throw new NotFoundException(`Admit card '${id}' not found.`);
    }

    const updated = await this.prisma.newsArticle.update({
      where: { id },
      data: {
        verificationState: targetState,
        revisionNumber: existing.revisionNumber + 1,
      },
    });

    await this.auditService?.record({
      adminId,
      action: `ADMIT_CARD_${targetState}`,
      entityType: 'AdmitCard',
      entityId: id,
      metadata: { fromState: existing.verificationState, toState: targetState },
    });

    return updated;
  }
}

@ApiTags('Admit Cards')
@Controller('admit-cards')
export class AdmitCardsController {
  constructor(private readonly service: AdmitCardsService) {}

  @Get()
  @ApiOperation({ summary: 'List verified admit card releases with official download links' })
  @ApiQuery({ name: 'state', required: false })
  list(
    @Query('state') state?: string,
    @Query('page') page?: string,
    @Query('pageSize') pageSize?: string,
  ) {
    return this.service.listAdmitCards({
      state,
      page: page ? Number(page) : 1,
      pageSize: pageSize ? Number(pageSize) : 20,
    });
  }

  @Get('admin')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:read')
  @ApiOperation({ summary: 'Admin: list all admit card announcements including drafts' })
  listAdmin(@Query('state') state?: string) {
    return this.service.listAdmitCards({ state, includeUnverified: true, pageSize: 50 });
  }

  @Post('admin')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:write')
  @ApiOperation({ summary: 'Admin: register a new admit card release awaiting verification' })
  create(
    @Body() dto: CreateAdmitCardDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.service.createAdmitCard(dto, admin.id);
  }

  @Patch('admin/:id/verify')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:write')
  @ApiOperation({ summary: 'Admin: verify/publish or reject an admit card release' })
  verify(
    @Param('id') id: string,
    @Body() dto: VerifyAdmitCardDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.service.verifyAdmitCard(id, dto.targetState, admin.id);
  }
}

@Module({
  imports: [AuditModule],
  controllers: [AdmitCardsController],
  providers: [AdmitCardsService],
  exports: [AdmitCardsService],
})
export class AdmitCardsModule {}
