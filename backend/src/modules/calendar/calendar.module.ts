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
import { IsBoolean, IsDateString, IsIn, IsOptional, IsString, Length } from 'class-validator';
import { PrismaService } from '../../prisma/prisma.service';
import { AuditModule, AuditService } from '../audit/audit.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  CurrentAdmin,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';

export const SUPPORTED_EXAM_EVENT_TYPES = [
  'APPLICATION_DEADLINE',
  'ADMIT_CARD',
  'EXAM_DATE',
  'EXAM_POSTPONEMENT',
  'RESULT',
  'COUNSELLING',
  'DOCUMENT_VERIFICATION',
] as const;

export interface PublicExamCalendarEventDto {
  id: string;
  recruitmentId: string;
  recruitmentTitle: string;
  authorityCode: string;
  authorityName: string;
  eventType: string;
  title: string;
  startsAtIso: string;
  endsAtIso: string | null;
  isCancelled: boolean;
  revisionNumber: number;
  officialUrl: string | null;
}

export class CreateExamEventDto {
  @ApiProperty()
  @IsString()
  recruitmentId!: string;

  @ApiProperty({ enum: SUPPORTED_EXAM_EVENT_TYPES })
  @IsIn(SUPPORTED_EXAM_EVENT_TYPES)
  eventType!: string;

  @ApiProperty()
  @IsString()
  @Length(4, 240)
  title!: string;

  @ApiProperty()
  @IsDateString()
  startsAtIso!: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsDateString()
  endsAtIso?: string;
}

export class UpdateExamEventScheduleDto {
  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  @Length(4, 240)
  title?: string;

  @ApiPropertyOptional({ enum: SUPPORTED_EXAM_EVENT_TYPES })
  @IsOptional()
  @IsIn(SUPPORTED_EXAM_EVENT_TYPES)
  eventType?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsDateString()
  startsAtIso?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsDateString()
  endsAtIso?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  isCancelled?: boolean;
}

@Injectable()
export class CalendarService {
  constructor(
    private readonly prisma: PrismaService,
    @Optional() private readonly auditService?: AuditService,
  ) {}

  async listEvents(params: {
    fromIso?: string;
    toIso?: string;
    eventType?: string;
    includeCancelled?: boolean;
  }) {
    const where = {
      ...(params.includeCancelled ? {} : { isCancelled: false }),
      ...(params.eventType ? { eventType: params.eventType.toUpperCase() } : {}),
      recruitment: {
        deletedAt: null,
        verificationState: { in: ['VERIFIED' as const, 'PUBLISHED' as const] },
      },
      ...(params.fromIso || params.toIso
        ? {
            startsAt: {
              ...(params.fromIso ? { gte: new Date(params.fromIso) } : {}),
              ...(params.toIso ? { lte: new Date(params.toIso) } : {}),
            },
          }
        : {}),
    };

    const rows = await this.prisma.examEvent.findMany({
      where,
      include: {
        recruitment: {
          include: {
            authority: true,
            officialLinks: true,
          },
        },
      },
      orderBy: { startsAt: 'asc' },
      take: 150,
    });

    const items: PublicExamCalendarEventDto[] = rows.map((ev) => ({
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
      officialUrl:
        ev.recruitment.officialLinks.find(
          (l) => l.linkType === 'NOTIFICATION' || l.linkType === 'OFFICIAL_NOTIFICATION',
        )?.url ??
        ev.recruitment.officialLinks[0]?.url ??
        null,
    }));

    return { items, totalCount: items.length };
  }

  async createEvent(dto: CreateExamEventDto, adminId: string) {
    const rec = await this.prisma.recruitment.findUnique({ where: { id: dto.recruitmentId } });
    if (!rec) {
      throw new NotFoundException(`Recruitment '${dto.recruitmentId}' not found.`);
    }

    const created = await this.prisma.examEvent.create({
      data: {
        recruitmentId: dto.recruitmentId,
        eventType: dto.eventType,
        title: dto.title.trim(),
        startsAt: new Date(dto.startsAtIso),
        endsAt: dto.endsAtIso ? new Date(dto.endsAtIso) : null,
        isCancelled: false,
      },
    });

    await this.auditService?.record({
      adminId,
      action: 'EXAM_EVENT_CREATED',
      entityType: 'ExamEvent',
      entityId: created.id,
      metadata: {
        recruitmentId: dto.recruitmentId,
        eventType: dto.eventType,
        startsAtIso: dto.startsAtIso,
      },
    });

    return created;
  }

  async updateEventSchedule(id: string, dto: UpdateExamEventScheduleDto, adminId: string) {
    const existing = await this.prisma.examEvent.findUnique({ where: { id } });
    if (!existing) {
      throw new NotFoundException(`ExamEvent '${id}' not found.`);
    }

    const updated = await this.prisma.$transaction(async (tx) => {
      const saved = await tx.examEvent.update({
        where: { id },
        data: {
          title: dto.title?.trim() ?? existing.title,
          eventType: dto.eventType ?? existing.eventType,
          startsAt: dto.startsAtIso ? new Date(dto.startsAtIso) : existing.startsAt,
          endsAt: dto.endsAtIso ? new Date(dto.endsAtIso) : existing.endsAt,
          isCancelled: dto.isCancelled ?? existing.isCancelled,
        },
      });

      const latestRev = await tx.contentRevision.findFirst({
        where: { entityType: 'EXAM_EVENT', entityId: id },
        orderBy: { revision: 'desc' },
      });
      await tx.contentRevision.create({
        data: {
          entityType: 'EXAM_EVENT',
          entityId: id,
          revision: (latestRev?.revision ?? 0) + 1,
          diffJson: {
            previousStartsAt: existing.startsAt.toISOString(),
            newStartsAt: saved.startsAt.toISOString(),
            previousCancelled: existing.isCancelled,
            newCancelled: saved.isCancelled,
            eventType: saved.eventType,
          },
          createdBy: adminId,
        },
      });

      return saved;
    });

    await this.auditService?.record({
      adminId,
      action: 'EXAM_EVENT_UPDATED',
      entityType: 'ExamEvent',
      entityId: id,
      metadata: { eventType: updated.eventType, isCancelled: updated.isCancelled },
    });

    return updated;
  }
}

@ApiTags('Exam Calendar')
@Controller('calendar')
export class CalendarController {
  constructor(private readonly service: CalendarService) {}

  @Get('events')
  @ApiOperation({
    summary:
      'List verified examination calendar events (exam dates, postponements, counselling, document verification, admit cards, results)',
  })
  @ApiQuery({ name: 'from', required: false })
  @ApiQuery({ name: 'to', required: false })
  @ApiQuery({ name: 'eventType', required: false })
  @ApiQuery({ name: 'includeCancelled', required: false })
  listEvents(
    @Query('from') fromIso?: string,
    @Query('to') toIso?: string,
    @Query('eventType') eventType?: string,
    @Query('includeCancelled') includeCancelled?: string,
  ) {
    return this.service.listEvents({
      fromIso,
      toIso,
      eventType,
      includeCancelled: includeCancelled === 'true',
    });
  }

  @Post('admin/events')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:write')
  @ApiOperation({ summary: 'Admin: create exam schedule, counselling, document verification, or postponement event' })
  createEvent(
    @Body() dto: CreateExamEventDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.service.createEvent(dto, admin.id);
  }

  @Patch('admin/events/:id')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:write')
  @ApiOperation({ summary: 'Admin: update, postpone, or cancel an exam schedule event with revision log' })
  updateEvent(
    @Param('id') id: string,
    @Body() dto: UpdateExamEventScheduleDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.service.updateEventSchedule(id, dto, admin.id);
  }
}

@Module({
  imports: [AuditModule],
  controllers: [CalendarController],
  providers: [CalendarService],
  exports: [CalendarService],
})
export class CalendarModule {}
