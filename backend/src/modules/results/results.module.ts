import {
  BadRequestException,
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
import { IsDateString, IsEnum, IsNumber, IsOptional, IsString, IsUrl, Length, Min } from 'class-validator';
import { PrismaService } from '../../prisma/prisma.service';
import { AuditModule, AuditService } from '../audit/audit.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  CurrentAdmin,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';

export class CreateResultOrAnswerKeyDto {
  @ApiProperty()
  @IsString()
  recruitmentId!: string;

  @ApiProperty()
  @IsString()
  @Length(4, 240)
  title!: string;

  @ApiProperty()
  @IsUrl({ protocols: ['https'], require_protocol: true })
  officialUrl!: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsDateString()
  publishedAtIso?: string;
}

export class VerifyRecordStateDto {
  @ApiProperty({ enum: [VerificationState.VERIFIED, VerificationState.PUBLISHED, VerificationState.REJECTED, VerificationState.WITHDRAWN] })
  @IsEnum(VerificationState)
  targetState!: VerificationState;
}

export class CreateCutoffRecordDto {
  @ApiProperty()
  @IsString()
  recruitmentId!: string;

  @ApiProperty()
  @IsString()
  @Length(1, 40)
  categoryCode!: string;

  @ApiProperty()
  @IsNumber()
  @Min(0)
  cutoffScore!: number;

  @ApiPropertyOptional()
  @IsOptional()
  @IsNumber()
  @Min(1)
  maxScore?: number;

  @ApiProperty()
  @IsString()
  @Length(2, 100)
  stageName!: string;
}

@Injectable()
export class ResultsService {
  constructor(
    private readonly prisma: PrismaService,
    @Optional() private readonly auditService?: AuditService,
  ) {}

  async listResults(params: {
    recruitmentId?: string;
    authorityCode?: string;
    page?: number;
    pageSize?: number;
    includeUnverified?: boolean;
  }) {
    const page = Math.max(1, Number(params.page) || 1);
    const pageSize = Math.min(50, Math.max(1, Number(params.pageSize) || 20));
    const where = {
      ...(params.includeUnverified
        ? {}
        : { verificationState: { in: ['VERIFIED' as const, 'PUBLISHED' as const] } }),
      ...(params.recruitmentId ? { recruitmentId: params.recruitmentId } : {}),
      ...(params.authorityCode
        ? { recruitment: { authority: { code: params.authorityCode.toUpperCase() } } }
        : {}),
    };

    const [rows, totalCount] = await Promise.all([
      this.prisma.result.findMany({
        where,
        include: { recruitment: { include: { authority: true } } },
        orderBy: { publishedAt: 'desc' },
        skip: (page - 1) * pageSize,
        take: pageSize,
      }),
      this.prisma.result.count({ where }),
    ]);

    return {
      items: rows.map((r) => ({
        id: r.id,
        recruitmentId: r.recruitmentId,
        recruitmentTitle: r.recruitment.title,
        authorityCode: r.recruitment.authority.code,
        authorityName: r.recruitment.authority.name,
        title: r.title,
        officialUrl: r.officialUrl,
        publishedAtIso: r.publishedAt.toISOString(),
        verificationStatus: r.verificationState,
      })),
      page,
      pageSize,
      totalCount,
    };
  }

  async createResult(dto: CreateResultOrAnswerKeyDto, adminId: string) {
    const rec = await this.prisma.recruitment.findUnique({ where: { id: dto.recruitmentId } });
    if (!rec) {
      throw new NotFoundException(`Recruitment '${dto.recruitmentId}' not found.`);
    }

    const created = await this.prisma.result.create({
      data: {
        recruitmentId: dto.recruitmentId,
        title: dto.title.trim(),
        officialUrl: dto.officialUrl.trim(),
        publishedAt: dto.publishedAtIso ? new Date(dto.publishedAtIso) : new Date(),
        verificationState: VerificationState.PENDING_REVIEW,
      },
    });

    await this.auditService?.record({
      adminId,
      action: 'RESULT_DRAFT_CREATED',
      entityType: 'Result',
      entityId: created.id,
      metadata: { recruitmentId: dto.recruitmentId, title: created.title },
    });

    return created;
  }

  async verifyResult(id: string, targetState: VerificationState, adminId: string) {
    const existing = await this.prisma.result.findUnique({ where: { id } });
    if (!existing) {
      throw new NotFoundException(`Result '${id}' not found.`);
    }

    const updated = await this.prisma.$transaction(async (tx) => {
      const saved = await tx.result.update({
        where: { id },
        data: { verificationState: targetState },
      });

      const latestRev = await tx.contentRevision.findFirst({
        where: { entityType: 'RESULT', entityId: id },
        orderBy: { revision: 'desc' },
      });
      await tx.contentRevision.create({
        data: {
          entityType: 'RESULT',
          entityId: id,
          revision: (latestRev?.revision ?? 0) + 1,
          diffJson: { fromState: existing.verificationState, toState: targetState },
          createdBy: adminId,
        },
      });
      return saved;
    });

    await this.auditService?.record({
      adminId,
      action: `RESULT_${targetState}`,
      entityType: 'Result',
      entityId: id,
      metadata: { fromState: existing.verificationState, toState: targetState },
    });

    return updated;
  }

  async listAnswerKeys(params: {
    recruitmentId?: string;
    authorityCode?: string;
    page?: number;
    pageSize?: number;
    includeUnverified?: boolean;
  }) {
    const page = Math.max(1, Number(params.page) || 1);
    const pageSize = Math.min(50, Math.max(1, Number(params.pageSize) || 20));
    const where = {
      ...(params.includeUnverified
        ? {}
        : { verificationState: { in: ['VERIFIED' as const, 'PUBLISHED' as const] } }),
      ...(params.recruitmentId ? { recruitmentId: params.recruitmentId } : {}),
      ...(params.authorityCode
        ? { recruitment: { authority: { code: params.authorityCode.toUpperCase() } } }
        : {}),
    };

    const [rows, totalCount] = await Promise.all([
      this.prisma.answerKey.findMany({
        where,
        include: { recruitment: { include: { authority: true } } },
        orderBy: { publishedAt: 'desc' },
        skip: (page - 1) * pageSize,
        take: pageSize,
      }),
      this.prisma.answerKey.count({ where }),
    ]);

    return {
      items: rows.map((k) => ({
        id: k.id,
        recruitmentId: k.recruitmentId,
        recruitmentTitle: k.recruitment.title,
        authorityCode: k.recruitment.authority.code,
        authorityName: k.recruitment.authority.name,
        title: k.title,
        officialUrl: k.officialUrl,
        publishedAtIso: k.publishedAt.toISOString(),
        verificationStatus: k.verificationState,
      })),
      page,
      pageSize,
      totalCount,
    };
  }

  async createAnswerKey(dto: CreateResultOrAnswerKeyDto, adminId: string) {
    const rec = await this.prisma.recruitment.findUnique({ where: { id: dto.recruitmentId } });
    if (!rec) {
      throw new NotFoundException(`Recruitment '${dto.recruitmentId}' not found.`);
    }

    const created = await this.prisma.answerKey.create({
      data: {
        recruitmentId: dto.recruitmentId,
        title: dto.title.trim(),
        officialUrl: dto.officialUrl.trim(),
        publishedAt: dto.publishedAtIso ? new Date(dto.publishedAtIso) : new Date(),
        verificationState: VerificationState.PENDING_REVIEW,
      },
    });

    await this.auditService?.record({
      adminId,
      action: 'ANSWER_KEY_DRAFT_CREATED',
      entityType: 'AnswerKey',
      entityId: created.id,
      metadata: { recruitmentId: dto.recruitmentId, title: created.title },
    });

    return created;
  }

  async verifyAnswerKey(id: string, targetState: VerificationState, adminId: string) {
    const existing = await this.prisma.answerKey.findUnique({ where: { id } });
    if (!existing) {
      throw new NotFoundException(`AnswerKey '${id}' not found.`);
    }

    const updated = await this.prisma.$transaction(async (tx) => {
      const saved = await tx.answerKey.update({
        where: { id },
        data: { verificationState: targetState },
      });

      const latestRev = await tx.contentRevision.findFirst({
        where: { entityType: 'ANSWER_KEY', entityId: id },
        orderBy: { revision: 'desc' },
      });
      await tx.contentRevision.create({
        data: {
          entityType: 'ANSWER_KEY',
          entityId: id,
          revision: (latestRev?.revision ?? 0) + 1,
          diffJson: { fromState: existing.verificationState, toState: targetState },
          createdBy: adminId,
        },
      });
      return saved;
    });

    await this.auditService?.record({
      adminId,
      action: `ANSWER_KEY_${targetState}`,
      entityType: 'AnswerKey',
      entityId: id,
      metadata: { fromState: existing.verificationState, toState: targetState },
    });

    return updated;
  }

  async listCutoffs(recruitmentId?: string) {
    const rows = await this.prisma.cutoffRecord.findMany({
      where: {
        ...(recruitmentId ? { recruitmentId } : {}),
        recruitment: { verificationState: { in: ['VERIFIED', 'PUBLISHED'] } },
      },
      include: { recruitment: { include: { authority: true } } },
      orderBy: [{ recruitmentId: 'asc' }, { stageName: 'asc' }],
      take: 100,
    });

    return rows.map((c) => ({
      id: c.id,
      recruitmentId: c.recruitmentId,
      recruitmentTitle: c.recruitment.title,
      authorityCode: c.recruitment.authority.code,
      categoryCode: c.categoryCode,
      cutoffScore: c.cutoffScore,
      maxScore: c.maxScore,
      stageName: c.stageName,
    }));
  }

  async createCutoff(dto: CreateCutoffRecordDto, adminId: string) {
    if (dto.maxScore !== undefined && dto.cutoffScore > dto.maxScore) {
      throw new BadRequestException('cutoffScore cannot exceed maxScore.');
    }
    const rec = await this.prisma.recruitment.findUnique({ where: { id: dto.recruitmentId } });
    if (!rec) {
      throw new NotFoundException(`Recruitment '${dto.recruitmentId}' not found.`);
    }

    const created = await this.prisma.cutoffRecord.create({
      data: {
        recruitmentId: dto.recruitmentId,
        categoryCode: dto.categoryCode.trim().toUpperCase(),
        cutoffScore: dto.cutoffScore,
        maxScore: dto.maxScore ?? null,
        stageName: dto.stageName.trim(),
      },
    });

    await this.auditService?.record({
      adminId,
      action: 'CUTOFF_RECORD_CREATED',
      entityType: 'CutoffRecord',
      entityId: created.id,
      metadata: {
        recruitmentId: dto.recruitmentId,
        categoryCode: created.categoryCode,
        stageName: created.stageName,
      },
    });

    return created;
  }
}

@ApiTags('Results & Answer Keys')
@Controller('results')
export class ResultsController {
  constructor(private readonly service: ResultsService) {}

  @Get()
  @ApiOperation({ summary: 'List verified examination results, merit lists, and selection lists' })
  @ApiQuery({ name: 'recruitmentId', required: false })
  @ApiQuery({ name: 'authorityCode', required: false })
  listResults(
    @Query('recruitmentId') recruitmentId?: string,
    @Query('authorityCode') authorityCode?: string,
    @Query('page') page?: string,
    @Query('pageSize') pageSize?: string,
  ) {
    return this.service.listResults({
      recruitmentId,
      authorityCode,
      page: page ? Number(page) : 1,
      pageSize: pageSize ? Number(pageSize) : 20,
    });
  }

  @Get('admin')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:read')
  @ApiOperation({ summary: 'Admin: list all results including pending review drafts' })
  listAdminResults(@Query('recruitmentId') recruitmentId?: string) {
    return this.service.listResults({ recruitmentId, includeUnverified: true, pageSize: 50 });
  }

  @Post('admin')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:write')
  @ApiOperation({ summary: 'Admin: register a new result / merit list / selection list awaiting verification' })
  createResult(
    @Body() dto: CreateResultOrAnswerKeyDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.service.createResult(dto, admin.id);
  }

  @Patch('admin/:id/verify')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:write')
  @ApiOperation({ summary: 'Admin: verify/publish or reject a result record' })
  verifyResult(
    @Param('id') id: string,
    @Body() dto: VerifyRecordStateDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.service.verifyResult(id, dto.targetState, admin.id);
  }

  @Get('answer-keys')
  @ApiOperation({ summary: 'List verified official answer keys' })
  @ApiQuery({ name: 'recruitmentId', required: false })
  @ApiQuery({ name: 'authorityCode', required: false })
  listAnswerKeys(
    @Query('recruitmentId') recruitmentId?: string,
    @Query('authorityCode') authorityCode?: string,
    @Query('page') page?: string,
    @Query('pageSize') pageSize?: string,
  ) {
    return this.service.listAnswerKeys({
      recruitmentId,
      authorityCode,
      page: page ? Number(page) : 1,
      pageSize: pageSize ? Number(pageSize) : 20,
    });
  }

  @Get('admin/answer-keys')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:read')
  @ApiOperation({ summary: 'Admin: list all answer keys including pending review drafts' })
  listAdminAnswerKeys(@Query('recruitmentId') recruitmentId?: string) {
    return this.service.listAnswerKeys({ recruitmentId, includeUnverified: true, pageSize: 50 });
  }

  @Post('admin/answer-keys')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:write')
  @ApiOperation({ summary: 'Admin: register a new official answer key awaiting verification' })
  createAnswerKey(
    @Body() dto: CreateResultOrAnswerKeyDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.service.createAnswerKey(dto, admin.id);
  }

  @Patch('admin/answer-keys/:id/verify')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:write')
  @ApiOperation({ summary: 'Admin: verify/publish or reject an answer key record' })
  verifyAnswerKey(
    @Param('id') id: string,
    @Body() dto: VerifyRecordStateDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.service.verifyAnswerKey(id, dto.targetState, admin.id);
  }

  @Get('cutoffs')
  @ApiOperation({ summary: 'List verified category-wise examination cutoff records' })
  @ApiQuery({ name: 'recruitmentId', required: false })
  listCutoffs(@Query('recruitmentId') recruitmentId?: string) {
    return this.service.listCutoffs(recruitmentId);
  }

  @Post('admin/cutoffs')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:write')
  @ApiOperation({ summary: 'Admin: record official category-wise cutoff marks for a recruitment' })
  createCutoff(
    @Body() dto: CreateCutoffRecordDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.service.createCutoff(dto, admin.id);
  }
}

@Module({
  imports: [AuditModule],
  controllers: [ResultsController],
  providers: [ResultsService],
  exports: [ResultsService],
})
export class ResultsModule {}
