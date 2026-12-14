import {
  BadRequestException,
  Body,
  Controller,
  Delete,
  Get,
  Injectable,
  Logger,
  Module,
  Param,
  Post,
  Put,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiPropertyOptional, ApiTags } from '@nestjs/swagger';
import {
  IsArray,
  IsBoolean,
  IsIn,
  IsISO8601,
  IsOptional,
  IsString,
  Length,
} from 'class-validator';
import { PrismaService } from '../../prisma/prisma.service';
import {
  AdminRbacGuard,
  CurrentAuthUser,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';
import { AuthModule } from '../auth/auth.module';
import { VerifiedFirebaseToken } from '../auth/firebase-admin.service';
import {
  NotificationDispatcherService,
  VerifiedBroadcastEventType,
} from './notification-dispatcher.service';

export class RegisterFcmTokenDto {
  @IsString()
  fcmToken!: string;

  @IsIn(['ANDROID', 'WEB'])
  platform!: 'ANDROID' | 'WEB';
}

export class ScheduleServerReminderDto {
  @IsOptional()
  @IsString()
  recruitmentId?: string;

  @IsIn([
    'APPLICATION_OPENING',
    'APPLICATION_CLOSING',
    'EXAM_DATE',
    'ADMIT_CARD',
    'RESULT',
    'CUSTOM',
  ])
  reminderType!: string;

  @IsISO8601()
  triggerAtIso!: string;
}

export class UpdateNotificationPreferencesDto {
  @ApiPropertyOptional() @IsOptional() @IsBoolean() notificationsEnabled?: boolean;
  @ApiPropertyOptional() @IsOptional() @IsArray() @IsString({ each: true }) preferredStates?: string[];
  @ApiPropertyOptional() @IsOptional() @IsArray() @IsString({ each: true }) preferredAuthorities?: string[];
  @ApiPropertyOptional() @IsOptional() @IsArray() @IsString({ each: true }) examInterests?: string[];
  @ApiPropertyOptional() @IsOptional() @IsBoolean() newsAlertsEnabled?: boolean;
  @ApiPropertyOptional() @IsOptional() @IsBoolean() resultAlertsEnabled?: boolean;
  @ApiPropertyOptional() @IsOptional() @IsBoolean() deadlineAlertsEnabled?: boolean;
}

export class AdminBroadcastDto {
  @IsIn(['RECRUITMENT', 'NEWS_ARTICLE', 'RESULT', 'ADMIT_CARD', 'ANSWER_KEY'])
  entityType!: 'RECRUITMENT' | 'NEWS_ARTICLE' | 'RESULT' | 'ADMIT_CARD' | 'ANSWER_KEY';

  @IsString()
  entityId!: string;

  @IsIn([
    'NEW_RECRUITMENT',
    'DEADLINE_EXTENSION',
    'EXAM_POSTPONEMENT',
    'RECRUITMENT_CANCELLATION',
    'NEW_RESULT',
    'NEW_ANSWER_KEY',
    'NEW_ADMIT_CARD',
    'NEW_NEWS',
  ])
  eventType!: VerifiedBroadcastEventType;

  @IsString()
  @Length(4, 120)
  title!: string;

  @IsString()
  @Length(4, 220)
  body!: string;

  @IsOptional() @IsString() authorityCode?: string;
  @IsOptional() @IsArray() @IsString({ each: true }) stateCodes?: string[];
}

@Injectable()
export class NotificationsService {
  private readonly logger = new Logger(NotificationsService.name);

  constructor(private readonly prisma: PrismaService) {}

  private async ensureUserId(authUser: VerifiedFirebaseToken): Promise<string> {
    const user = await this.prisma.user.upsert({
      where: { firebaseUid: authUser.uid },
      update: {},
      create: { firebaseUid: authUser.uid, email: authUser.email ?? null },
    });
    return user.id;
  }

  async registerToken(authUser: VerifiedFirebaseToken, dto: RegisterFcmTokenDto) {
    if (dto.fcmToken.trim().length < 10) {
      throw new BadRequestException('Invalid FCM registration token.');
    }
    const userId = await this.ensureUserId(authUser);
    return this.prisma.notificationToken.upsert({
      where: { fcmToken: dto.fcmToken.trim() },
      update: { userId, platform: dto.platform },
      create: { userId, fcmToken: dto.fcmToken.trim(), platform: dto.platform },
    });
  }

  async unregisterToken(authUser: VerifiedFirebaseToken, token: string) {
    const userId = await this.ensureUserId(authUser);
    await this.prisma.notificationToken.deleteMany({
      where: { userId, fcmToken: token },
    });
    return { removed: true };
  }

  async getPreferences(authUser: VerifiedFirebaseToken) {
    const userId = await this.ensureUserId(authUser);
    return this.prisma.userPreference.upsert({
      where: { userId },
      update: {},
      create: { userId },
    });
  }

  async updatePreferences(
    authUser: VerifiedFirebaseToken,
    dto: UpdateNotificationPreferencesDto,
  ) {
    const userId = await this.ensureUserId(authUser);
    return this.prisma.userPreference.upsert({
      where: { userId },
      update: {
        ...(dto.notificationsEnabled !== undefined
          ? { notificationsEnabled: dto.notificationsEnabled }
          : {}),
        ...(dto.preferredStates !== undefined
          ? { preferredStates: dto.preferredStates.map((s) => s.trim().toUpperCase()) }
          : {}),
        ...(dto.preferredAuthorities !== undefined
          ? { preferredAuthorities: dto.preferredAuthorities.map((a) => a.trim().toUpperCase()) }
          : {}),
        ...(dto.examInterests !== undefined ? { examInterests: dto.examInterests } : {}),
        ...(dto.newsAlertsEnabled !== undefined
          ? { newsAlertsEnabled: dto.newsAlertsEnabled }
          : {}),
        ...(dto.resultAlertsEnabled !== undefined
          ? { resultAlertsEnabled: dto.resultAlertsEnabled }
          : {}),
        ...(dto.deadlineAlertsEnabled !== undefined
          ? { deadlineAlertsEnabled: dto.deadlineAlertsEnabled }
          : {}),
      },
      create: {
        userId,
        notificationsEnabled: dto.notificationsEnabled ?? true,
        preferredStates: (dto.preferredStates ?? []).map((s) => s.trim().toUpperCase()),
        preferredAuthorities: (dto.preferredAuthorities ?? []).map((a) => a.trim().toUpperCase()),
        examInterests: dto.examInterests ?? [],
        newsAlertsEnabled: dto.newsAlertsEnabled ?? true,
        resultAlertsEnabled: dto.resultAlertsEnabled ?? true,
        deadlineAlertsEnabled: dto.deadlineAlertsEnabled ?? true,
      },
    });
  }

  async listReminders(authUser: VerifiedFirebaseToken) {
    const userId = await this.ensureUserId(authUser);
    return this.prisma.deadlineReminder.findMany({
      where: { userId, isCancelled: false },
      orderBy: { triggerAt: 'asc' },
    });
  }

  async scheduleReminder(authUser: VerifiedFirebaseToken, dto: ScheduleServerReminderDto) {
    const userId = await this.ensureUserId(authUser);
    const triggerAt = new Date(dto.triggerAtIso);
    if (Number.isNaN(triggerAt.getTime())) {
      throw new BadRequestException('Invalid ISO-8601 triggerAtIso timestamp.');
    }

    if (dto.recruitmentId) {
      const existing = await this.prisma.deadlineReminder.findFirst({
        where: {
          userId,
          recruitmentId: dto.recruitmentId,
          reminderType: dto.reminderType,
          isCancelled: false,
        },
      });
      if (existing) {
        return this.prisma.deadlineReminder.update({
          where: { id: existing.id },
          data: { triggerAt },
        });
      }
    }

    return this.prisma.deadlineReminder.create({
      data: {
        userId,
        recruitmentId: dto.recruitmentId ?? null,
        reminderType: dto.reminderType,
        triggerAt,
        isCancelled: false,
      },
    });
  }

  async cancelRemindersForRecruitment(recruitmentId: string) {
    const res = await this.prisma.deadlineReminder.updateMany({
      where: { recruitmentId, isCancelled: false },
      data: { isCancelled: true },
    });
    this.logger.log(
      JSON.stringify({
        event: 'reminders_cancelled_for_recruitment',
        recruitmentId,
        cancelledCount: res.count,
      }),
    );
    return { recruitmentId, cancelledCount: res.count };
  }

  buildDeduplicationKey(recruitmentId: string, eventType: string, revisionNumber: number): string {
    return `${recruitmentId}:${eventType}:rev${revisionNumber}`;
  }
}

@ApiTags('Notifications & Reminders')
@ApiBearerAuth()
@UseGuards(FirebaseAuthGuard)
@Controller('notifications')
export class NotificationsController {
  constructor(
    private readonly service: NotificationsService,
    private readonly dispatcher: NotificationDispatcherService,
  ) {}

  @Post('tokens')
  @ApiOperation({ summary: 'Register or refresh device FCM token for verified exam alerts' })
  registerToken(
    @CurrentAuthUser() user: VerifiedFirebaseToken,
    @Body() dto: RegisterFcmTokenDto,
  ) {
    return this.service.registerToken(user, dto);
  }

  @Delete('tokens/:token')
  @ApiOperation({ summary: 'Remove device FCM token' })
  unregisterToken(
    @CurrentAuthUser() user: VerifiedFirebaseToken,
    @Param('token') token: string,
  ) {
    return this.service.unregisterToken(user, token);
  }

  @Get('preferences')
  @ApiOperation({ summary: 'Get personalized state, authority, and exam alert preferences' })
  getPreferences(@CurrentAuthUser() user: VerifiedFirebaseToken) {
    return this.service.getPreferences(user);
  }

  @Put('preferences')
  @ApiOperation({ summary: 'Update personalized notification preferences' })
  updatePreferences(
    @CurrentAuthUser() user: VerifiedFirebaseToken,
    @Body() dto: UpdateNotificationPreferencesDto,
  ) {
    return this.service.updatePreferences(user, dto);
  }

  @Get('reminders')
  @ApiOperation({ summary: 'List active server-synced deadline reminders' })
  listReminders(@CurrentAuthUser() user: VerifiedFirebaseToken) {
    return this.service.listReminders(user);
  }

  @Post('reminders')
  @ApiOperation({ summary: 'Schedule or update deduplicated UTC deadline reminder' })
  scheduleReminder(
    @CurrentAuthUser() user: VerifiedFirebaseToken,
    @Body() dto: ScheduleServerReminderDto,
  ) {
    return this.service.scheduleReminder(user, dto);
  }

  @Get('admin/dispatches')
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:read')
  @ApiOperation({ summary: 'Admin: inspect personalized FCM dispatch logs and delivery metrics' })
  listAdminDispatches(@Query('limit') limit?: string) {
    return this.dispatcher.listDispatches(limit ? Number(limit) : 50);
  }

  @Post('admin/broadcast')
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('news:write')
  @ApiOperation({ summary: 'Admin: trigger deduplicated personalized FCM dispatch for a verified update' })
  adminBroadcast(@Body() dto: AdminBroadcastDto) {
    return this.dispatcher.dispatchVerifiedUpdate({
      ...dto,
      revisionNumber: 1,
    });
  }
}

@Module({
  imports: [AuthModule],
  controllers: [NotificationsController],
  providers: [NotificationsService, NotificationDispatcherService],
  exports: [NotificationsService, NotificationDispatcherService],
})
export class NotificationsModule {}
