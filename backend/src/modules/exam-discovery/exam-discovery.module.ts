import {
  Body,
  Controller,
  Get,
  Headers,
  Module,
  Param,
  Post,
  Query,
  UnauthorizedException,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiProperty, ApiPropertyOptional, ApiTags } from '@nestjs/swagger';
import { ProposedAuthorityStatus, VerificationState } from '@prisma/client';
import { IsArray, IsBoolean, IsEnum, IsIn, IsOptional, IsString } from 'class-validator';
import { AuditModule } from '../audit/audit.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  CurrentAdmin,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';
import { AuthModule } from '../auth/auth.module';
import { CollectorsModule } from '../collectors/collectors.module';
import { SearchModule } from '../search/search.module';
import { VerificationModule } from '../verification/verification.module';
import { VerificationCenterService } from '../verification/verification-center.service';
import {
  evaluateStrictBulkApprovalCriteria,
  ExamDiscoveryService,
} from './exam-discovery.service';

export class RunDiscoveryDto {
  @ApiPropertyOptional() @IsOptional() @IsString() stateCode?: string;
  @ApiPropertyOptional({ type: [String] })
  @IsOptional()
  @IsArray()
  @IsString({ each: true })
  sourceIds?: string[];
}

export class BulkApproveStrictDto {
  @ApiProperty({ type: [String] })
  @IsArray()
  @IsString({ each: true })
  queueItemIds!: string[];

  @ApiPropertyOptional() @IsOptional() @IsString() reviewNotes?: string;
}

export class UnpublishRecruitmentDto {
  @ApiPropertyOptional() @IsOptional() @IsString() reason?: string;
  @ApiPropertyOptional({ enum: VerificationState })
  @IsOptional()
  @IsEnum(VerificationState)
  targetState?: VerificationState;
}

export class ReviewProposedAuthorityDto {
  @ApiProperty({ enum: ['APPROVE', 'REJECT'] })
  @IsIn(['APPROVE', 'REJECT'])
  decision!: 'APPROVE' | 'REJECT';

  @ApiPropertyOptional() @IsOptional() @IsString() adapterType?: string;
  @ApiPropertyOptional() @IsOptional() @IsString() reviewNotes?: string;
  @ApiPropertyOptional() @IsOptional() @IsBoolean() createSource?: boolean;
}

@ApiTags('Exam Discovery Intelligence')
@Controller('exam-discovery')
export class ExamDiscoveryController {
  constructor(
    private readonly discoveryService: ExamDiscoveryService,
    private readonly verificationCenter: VerificationCenterService,
  ) {}

  @Get('metrics')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('recruitment:read')
  @ApiOperation({ summary: 'Get Automatic Exam Discovery dashboard KPIs and scheduler status' })
  getMetrics() {
    return this.discoveryService.getDiscoveryMetrics();
  }

  @Get('exams')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('recruitment:read')
  @ApiOperation({ summary: 'List discovered & queued examinations for Admin Discovery review' })
  listDiscoveryExams(@Query('status') status?: VerificationState) {
    return this.verificationCenter.listQueueItems({ status });
  }

  @Get('exams/:queueItemId/review')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('recruitment:read')
  @ApiOperation({ summary: 'Get full examination review dossier with evidence, versions, and strict bulk check' })
  async getReviewDossier(@Param('queueItemId') queueItemId: string) {
    const dossier = await this.verificationCenter.getVerificationDossier(queueItemId);
    const rec = dossier.extractedRecord;
    const strictCheck = rec
      ? evaluateStrictBulkApprovalCriteria({
          status: dossier.queueItem.status,
          overallConfidence: rec.overallConfidence,
          missingFields: rec.missingFields,
          sourceUrl: rec.sourceUrl,
          evidenceCount: dossier.evidence.length,
          highConfidenceEvidenceCount: dossier.evidence.filter((e) => e.confidenceScore >= 0.75)
            .length,
          documentSafetyScanPassed: dossier.sourceDocument
            ? dossier.sourceDocument.safetyScanPassed
            : null,
        })
      : { eligible: false, reasons: ['No extracted examination record linked.'] };

    return { ...dossier, strictBulkApproval: strictCheck };
  }

  @Post('run')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'Trigger nationwide or filtered official exam discovery run' })
  runDiscovery(@Body() dto: RunDiscoveryDto) {
    return this.discoveryService.runNationwideDiscovery(dto);
  }

  @Post('scheduler/tick')
  @ApiOperation({ summary: 'Cloud Scheduler / background cron endpoint for due exam discovery sources' })
  async schedulerTick(@Headers('x-scheduler-secret') secret?: string) {
    const expected = process.env.SCHEDULER_SECRET?.trim();
    if (!expected || secret !== expected) {
      throw new UnauthorizedException('Valid X-Scheduler-Secret header is required.');
    }
    return this.discoveryService.runNationwideDiscovery();
  }

  @Post('bulk-approve')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('recruitment:verify')
  @ApiOperation({ summary: 'Bulk approve only exams meeting strict verification requirements' })
  bulkApprove(@Body() dto: BulkApproveStrictDto, @CurrentAdmin() admin: AuthenticatedAdmin) {
    return this.discoveryService.bulkApproveStrict(dto.queueItemIds, admin.id, dto.reviewNotes);
  }

  @Post('recruitments/:id/unpublish')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('recruitment:verify')
  @ApiOperation({ summary: 'Unpublish a published recruitment safely with audit logging' })
  unpublish(
    @Param('id') id: string,
    @Body() dto: UnpublishRecruitmentDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.discoveryService.unpublishRecruitment(
      id,
      admin.id,
      dto.reason,
      dto.targetState ?? VerificationState.WITHDRAWN,
    );
  }

  @Post('extracted/:id/upsert-draft')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('recruitment:write')
  @ApiOperation({ summary: 'Auto-insert or update an extracted exam strictly as DRAFT/PENDING_REVIEW' })
  upsertDraft(@Param('id') id: string, @CurrentAdmin() admin: AuthenticatedAdmin) {
    return this.discoveryService.autoUpsertDraftExam(id, admin.id);
  }

  @Get('proposed-authorities')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('recruitment:read')
  @ApiOperation({ summary: 'List unknown official authorities discovered and awaiting admin approval' })
  listProposedAuthorities(@Query('status') status?: ProposedAuthorityStatus) {
    return this.discoveryService.listProposedAuthorities(status);
  }

  @Post('proposed-authorities/:id/decision')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('authority:manage')
  @ApiOperation({ summary: 'Approve or reject a discovered unknown examination authority' })
  reviewProposedAuthority(
    @Param('id') id: string,
    @Body() dto: ReviewProposedAuthorityDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.discoveryService.reviewProposedAuthority(id, dto.decision, admin.id, {
      adapterType: dto.adapterType,
      reviewNotes: dto.reviewNotes,
      createSource: dto.createSource,
    });
  }
}

@Module({
  imports: [AuthModule, AuditModule, CollectorsModule, VerificationModule, SearchModule],
  controllers: [ExamDiscoveryController],
  providers: [ExamDiscoveryService],
  exports: [ExamDiscoveryService],
})
export class ExamDiscoveryModule {}
