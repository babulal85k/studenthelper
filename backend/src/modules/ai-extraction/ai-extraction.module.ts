import {
  Body,
  Controller,
  Get,
  Module,
  Param,
  Post,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiPropertyOptional, ApiTags } from '@nestjs/swagger';
import { VerificationState } from '@prisma/client';
import { IsBoolean, IsOptional, IsString } from 'class-validator';
import { AuditModule } from '../audit/audit.module';
import { DeduplicationModule } from '../deduplication/deduplication.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  CurrentAdmin,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';
import { AiExtractionService } from './ai-extraction.service';
import { ConditionalOcrService } from './ocr.provider';

export class TriggerOcrDto {
  @ApiPropertyOptional({ default: false })
  @IsOptional()
  @IsBoolean()
  force?: boolean;
}

export class TriggerExtractionDto {
  @ApiPropertyOptional({ default: 'RECRUITMENT' })
  @IsOptional()
  @IsString()
  recordType?: string;

  @ApiPropertyOptional({ default: false })
  @IsOptional()
  @IsBoolean()
  forceDeterministic?: boolean;
}

@ApiTags('ai-extraction')
@ApiBearerAuth()
@UseGuards(FirebaseAuthGuard, AdminRbacGuard)
@Controller('ai-extraction')
export class AiExtractionController {
  constructor(
    private readonly aiExtractionService: AiExtractionService,
    private readonly ocrService: ConditionalOcrService,
  ) {}

  @Get('providers')
  @RequirePermissions('source:read')
  @ApiOperation({ summary: 'Report configured server-side OCR and AI extraction providers' })
  getProviderStatus() {
    return {
      aiProvider: this.aiExtractionService.getConfiguredAiProvider(),
      ocrProvider: this.ocrService.getConfiguredProvider(),
      directAutoPublishAllowed: false,
    };
  }

  @Get('records')
  @RequirePermissions('source:read')
  @ApiOperation({ summary: 'List AI/deterministic extracted recruitment records pending verification' })
  listRecords(@Query('status') status?: VerificationState) {
    return this.aiExtractionService.listExtractedRecords(status);
  }

  @Get('records/:id')
  @RequirePermissions('source:read')
  @ApiOperation({ summary: 'Get extracted record with page-level supporting document evidence' })
  getRecord(@Param('id') id: string) {
    return this.aiExtractionService.getExtractedRecordById(id);
  }

  @Post('documents/:documentId/ocr')
  @RequirePermissions('source:ingest')
  @ApiOperation({ summary: 'Run conditional OCR on a scanned official document (skipped if native text exists)' })
  triggerOcr(
    @Param('documentId') documentId: string,
    @Body() dto: TriggerOcrDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.aiExtractionService.runConditionalOcr(documentId, admin.id, dto.force ?? false);
  }

  @Post('documents/:documentId/extract')
  @RequirePermissions('source:ingest')
  @ApiOperation({
    summary: 'Extract structured fields and page-level evidence into EXTRACTED state (never publishes directly)',
  })
  triggerExtraction(
    @Param('documentId') documentId: string,
    @Body() dto: TriggerExtractionDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.aiExtractionService.extractFromDocument(documentId, admin.id, {
      recordType: dto.recordType,
      forceDeterministic: dto.forceDeterministic,
    });
  }
}

@Module({
  imports: [AuditModule, DeduplicationModule],
  controllers: [AiExtractionController],
  providers: [ConditionalOcrService, AiExtractionService],
  exports: [ConditionalOcrService, AiExtractionService],
})
export class AiExtractionModule {}
