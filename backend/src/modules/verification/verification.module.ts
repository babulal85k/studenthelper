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
  Res,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiProperty, ApiPropertyOptional, ApiTags } from '@nestjs/swagger';
import { VerificationState } from '@prisma/client';
import { IsEnum, IsIn, IsOptional, IsString } from 'class-validator';
import * as fs from 'fs';
import { PrismaService } from '../../prisma/prisma.service';
import { AuditModule, AuditService } from '../audit/audit.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  CurrentAdmin,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';
import { FirestoreSyncModule } from '../firestore-sync/firestore-sync.module';
import { NotificationsModule } from '../notifications/notifications.module';
import { SearchModule, TypesenseSearchService } from '../search/search.module';
import { PublishingService } from './publishing.service';
import { ReviewDecision, VerificationCenterService } from './verification-center.service';

const ALLOWED_TRANSITIONS: Record<VerificationState, VerificationState[]> = {
  [VerificationState.DRAFT]: [
    VerificationState.DISCOVERED,
    VerificationState.EXTRACTED,
    VerificationState.PENDING_REVIEW,
    VerificationState.REJECTED,
  ],
  [VerificationState.DISCOVERED]: [
    VerificationState.EXTRACTED,
    VerificationState.PENDING_REVIEW,
    VerificationState.REJECTED,
  ],
  [VerificationState.EXTRACTED]: [
    VerificationState.PENDING_REVIEW,
    VerificationState.REJECTED,
  ],
  [VerificationState.PENDING_REVIEW]: [
    VerificationState.VERIFIED,
    VerificationState.REJECTED,
  ],
  [VerificationState.VERIFIED]: [
    VerificationState.PUBLISHED,
    VerificationState.PENDING_REVIEW,
    VerificationState.WITHDRAWN,
  ],
  [VerificationState.PUBLISHED]: [
    VerificationState.UPDATED,
    VerificationState.PENDING_REVIEW,
    VerificationState.WITHDRAWN,
    VerificationState.ARCHIVED,
  ],
  [VerificationState.UPDATED]: [
    VerificationState.PENDING_REVIEW,
    VerificationState.VERIFIED,
    VerificationState.PUBLISHED,
    VerificationState.WITHDRAWN,
    VerificationState.ARCHIVED,
  ],
  [VerificationState.REJECTED]: [VerificationState.PENDING_REVIEW, VerificationState.ARCHIVED],
  [VerificationState.WITHDRAWN]: [VerificationState.ARCHIVED],
  [VerificationState.ARCHIVED]: [],
};

export class TransitionVerificationDto {
  @ApiProperty({ enum: VerificationState })
  @IsEnum(VerificationState)
  targetState!: VerificationState;

  @ApiProperty({ required: false })
  @IsOptional()
  @IsString()
  actorAdminId?: string;

  @ApiProperty({ required: false })
  @IsOptional()
  @IsString()
  comment?: string;

  @ApiProperty({ required: false })
  @IsOptional()
  @IsString()
  revisionSummary?: string;
}

@Injectable()
export class VerificationService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly auditService: AuditService,
    private readonly searchService: TypesenseSearchService,
  ) {}

  isTransitionAllowed(fromState: VerificationState, toState: VerificationState): boolean {
    return ALLOWED_TRANSITIONS[fromState]?.includes(toState) ?? false;
  }

  async transitionRecruitment(recruitmentId: string, dto: TransitionVerificationDto) {
    const existing = await this.prisma.recruitment.findUnique({
      where: { id: recruitmentId },
      include: {
        authority: true,
        category: true,
        states: true,
        vacancyTotals: true,
        dates: true,
        qualificationRules: true,
      },
    });
    if (!existing) {
      throw new NotFoundException(`Recruitment '${recruitmentId}' not found.`);
    }

    if (!this.isTransitionAllowed(existing.verificationState, dto.targetState)) {
      throw new BadRequestException(
        `Invalid verification transition from ${existing.verificationState} to ${dto.targetState}.`,
      );
    }

    const now = new Date();
    const shouldIncrementRevision =
      existing.verificationState === VerificationState.PUBLISHED &&
      dto.targetState === VerificationState.PENDING_REVIEW;

    const resolvedActorId = dto.actorAdminId;
    if (!resolvedActorId) {
      throw new BadRequestException('Verified admin actor ID is required.');
    }

    const updated = await this.prisma.$transaction(async (tx) => {
      const nextRevision = shouldIncrementRevision
        ? existing.revisionNumber + 1
        : existing.revisionNumber;

      const saved = await tx.recruitment.update({
        where: { id: recruitmentId },
        data: {
          verificationState: dto.targetState,
          revisionNumber: nextRevision,
          lastVerifiedAt:
            dto.targetState === VerificationState.VERIFIED ||
            dto.targetState === VerificationState.PUBLISHED
              ? now
              : existing.lastVerifiedAt,
          publishedAt:
            dto.targetState === VerificationState.PUBLISHED ? now : existing.publishedAt,
        },
      });

      await tx.verificationLog.create({
        data: {
          recruitmentId,
          actorAdminId: resolvedActorId,
          fromState: existing.verificationState,
          toState: dto.targetState,
          comment: dto.comment,
        },
      });

      if (dto.revisionSummary) {
        await tx.recruitmentUpdate.create({
          data: {
            recruitmentId,
            revision: nextRevision,
            summary: dto.revisionSummary,
          },
        });
      }

      await tx.contentRevision.create({
        data: {
          entityType: 'RECRUITMENT',
          entityId: recruitmentId,
          revision: nextRevision,
          diffJson: {
            fromState: existing.verificationState,
            toState: dto.targetState,
            comment: dto.comment ?? null,
          },
          createdBy: resolvedActorId,
        },
      });

      return saved;
    });

    await this.auditService.record({
      adminId: resolvedActorId,
      action: `RECRUITMENT_${dto.targetState}`,
      entityType: 'RECRUITMENT',
      entityId: recruitmentId,
      metadata: {
        fromState: existing.verificationState,
        toState: dto.targetState,
      },
    });

    if (
      dto.targetState === VerificationState.VERIFIED ||
      dto.targetState === VerificationState.PUBLISHED
    ) {
      const closingDate = existing.dates.find((d) => d.dateType === 'CLOSING')?.eventDate;
      await this.searchService.upsertRecruitment({
        id: existing.id,
        title: existing.title,
        reference_number: existing.referenceNumber,
        authority_code: existing.authority.code,
        authority_name: existing.authority.name,
        category: existing.category.slug,
        state_codes: existing.states.map((s) => s.stateCode),
        qualification_summary: existing.qualificationRules
          .map((q) => q.requiredLevel)
          .join(', '),
        closing_at_ts: closingDate ? Math.floor(closingDate.getTime() / 1000) : 0,
        vacancy_count: existing.vacancyTotals.reduce((a, b) => a + b.totalCount, 0),
        verification_state: dto.targetState,
      });
    } else if (
      dto.targetState === VerificationState.WITHDRAWN ||
      dto.targetState === VerificationState.ARCHIVED ||
      dto.targetState === VerificationState.REJECTED
    ) {
      await this.searchService.removeRecruitment(existing.id);
    }

    return updated;
  }
}

export class CorrectEvidenceFieldDto {
  @ApiProperty()
  @IsString()
  correctedValue!: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  note?: string;
}

export class ReviewQueueDecisionDto {
  @ApiProperty({ enum: ['APPROVE', 'REJECT', 'REQUEST_CORRECTION', 'WITHDRAW'] })
  @IsIn(['APPROVE', 'REJECT', 'REQUEST_CORRECTION', 'WITHDRAW'])
  decision!: ReviewDecision;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  reviewNotes?: string;
}

export class PublishExtractedDto {
  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  categorySlug?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  revisionSummary?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  comment?: string;
}

export class PublishRawNewsDto {
  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  categorySlug?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  headline?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  shortSummary?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  stateCode?: string;
}

@ApiTags('Verification')
@ApiBearerAuth()
@UseGuards(FirebaseAuthGuard, AdminRbacGuard)
@Controller({ path: 'verification', version: '1' })
export class VerificationController {
  constructor(
    private readonly verificationService: VerificationService,
    private readonly verificationCenter: VerificationCenterService,
    private readonly publishingService: PublishingService,
  ) {}

  @Get('queue')
  @RequirePermissions('recruitment:verify')
  @ApiOperation({ summary: 'List Human Verification Center queue items (extracted records & change events)' })
  listQueue(
    @Query('status') status?: VerificationState,
    @Query('entityType') entityType?: string,
  ) {
    return this.verificationCenter.listQueueItems({ status, entityType });
  }

  @Get('discovered')
  @RequirePermissions('recruitment:read')
  @ApiOperation({ summary: 'List newly discovered raw official notices awaiting extraction & review' })
  listDiscovered(@Query('limit') limit?: string) {
    return this.verificationCenter.listDiscoveredNotices(limit ? Number(limit) : 100);
  }

  @Get('queue/:queueItemId/dossier')
  @RequirePermissions('recruitment:verify')
  @ApiOperation({ summary: 'Fetch complete side-by-side verification dossier with PDF evidence and revisions' })
  getDossier(@Param('queueItemId') queueItemId: string) {
    return this.verificationCenter.getVerificationDossier(queueItemId);
  }

  @Patch('evidence/:evidenceId')
  @RequirePermissions('recruitment:verify')
  @ApiOperation({ summary: 'Correct an inaccurate extracted field while preserving original evidence and revision history' })
  correctField(
    @Param('evidenceId') evidenceId: string,
    @Body() dto: CorrectEvidenceFieldDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.verificationCenter.correctEvidenceField(evidenceId, dto, admin.id);
  }

  @Post('queue/:queueItemId/decision')
  @RequirePermissions('recruitment:verify')
  @ApiOperation({ summary: 'Approve (OFFICIALLY_VERIFIED), reject, withdraw, or request corrections on a queue item' })
  reviewDecision(
    @Param('queueItemId') queueItemId: string,
    @Body() dto: ReviewQueueDecisionDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.verificationCenter.reviewQueueItem(queueItemId, dto, admin.id);
  }

  @Get('documents/:documentId/preview')
  @RequirePermissions('recruitment:verify')
  @ApiOperation({ summary: 'Stream immutable official PDF/image document inline for side-by-side verification' })
  async previewOfficialDocument(
    @Param('documentId') documentId: string,
    @Res() res: { setHeader: (k: string, v: string) => void; send: (buf: Buffer) => void },
  ) {
    const file = await this.verificationCenter.getImmutableDocumentFile(documentId);
    res.setHeader('Content-Type', file.mimeType);
    res.setHeader('Content-Disposition', `inline; filename="${file.fileName.replace(/"/g, '')}"`);
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.send(fs.readFileSync(file.filePath));
  }

  @Post('extracted/:extractedRecordId/publish')
  @RequirePermissions('recruitment:verify')
  @ApiOperation({
    summary: 'Atomically publish a human-VERIFIED ExtractedRecord into normalized Recruitment tables & Typesense',
  })
  publishVerifiedExtracted(
    @Param('extractedRecordId') extractedRecordId: string,
    @Body() dto: PublishExtractedDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.publishingService.publishVerifiedExtractedRecord(
      extractedRecordId,
      admin.id,
      dto,
    );
  }

  @Post('discovered/:rawArticleId/publish-news')
  @RequirePermissions('news:write')
  @ApiOperation({
    summary: 'Publish a reviewed RawArticle into NewsArticle with strict copyright-safe attribution',
  })
  publishDiscoveredToNews(
    @Param('rawArticleId') rawArticleId: string,
    @Body() dto: PublishRawNewsDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.publishingService.publishRawArticleToNews(rawArticleId, admin.id, dto);
  }

  @Post('recruitments/:id/transition')
  @RequirePermissions('recruitment:verify')
  @ApiOperation({ summary: 'Transition a recruitment through the verification state machine' })
  transition(
    @Param('id') id: string,
    @Body() dto: TransitionVerificationDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.verificationService.transitionRecruitment(id, {
      ...dto,
      actorAdminId: admin.id,
    });
  }
}

@Module({
  imports: [AuditModule, SearchModule, NotificationsModule, FirestoreSyncModule],
  controllers: [VerificationController],
  providers: [VerificationService, VerificationCenterService, PublishingService],
  exports: [VerificationService, VerificationCenterService, PublishingService],
})
export class VerificationModule {}
