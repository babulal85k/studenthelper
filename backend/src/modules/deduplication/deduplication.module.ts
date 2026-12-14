import {
  Controller,
  Get,
  Module,
  Param,
  Post,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { ChangeEventType } from '@prisma/client';
import { AuditModule } from '../audit/audit.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  CurrentAdmin,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';
import { DeduplicationService } from './deduplication.service';

@ApiTags('deduplication')
@ApiBearerAuth()
@UseGuards(FirebaseAuthGuard, AdminRbacGuard)
@Controller('deduplication')
export class DeduplicationController {
  constructor(private readonly deduplicationService: DeduplicationService) {}

  @Get('change-events')
  @RequirePermissions('source:read')
  @ApiOperation({ summary: 'List detected official recruitment change events awaiting or completing review' })
  listChangeEvents(
    @Query('changeType') changeType?: ChangeEventType,
    @Query('sourceId') sourceId?: string,
    @Query('requiresReview') requiresReview?: string,
  ) {
    return this.deduplicationService.listChangeEvents({
      changeType,
      sourceId,
      requiresReview: requiresReview === undefined ? undefined : requiresReview === 'true',
    });
  }

  @Get('revisions/:entityType/:entityId')
  @RequirePermissions('source:read')
  @ApiOperation({ summary: 'View immutable revision history for an extracted record or recruitment' })
  getRevisionHistory(
    @Param('entityType') entityType: string,
    @Param('entityId') entityId: string,
  ) {
    return this.deduplicationService.getRevisionHistory(entityType, entityId);
  }

  @Post('evaluate/:extractedRecordId')
  @RequirePermissions('source:ingest')
  @ApiOperation({
    summary: 'Run duplicate detection, diff classification, and immutable revision recording on an extracted record',
  })
  evaluateRecord(
    @Param('extractedRecordId') extractedRecordId: string,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.deduplicationService.evaluateExtractedRecord(extractedRecordId, admin.id);
  }

  @Post('change-events/:eventId/acknowledge')
  @RequirePermissions('verification:review')
  @ApiOperation({ summary: 'Acknowledge a reviewed change event with audit log' })
  acknowledgeEvent(
    @Param('eventId') eventId: string,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.deduplicationService.acknowledgeChangeEvent(eventId, admin.id);
  }
}

@Module({
  imports: [AuditModule],
  controllers: [DeduplicationController],
  providers: [DeduplicationService],
  exports: [DeduplicationService],
})
export class DeduplicationModule {}
