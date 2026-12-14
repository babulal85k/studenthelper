import {
  Body,
  Controller,
  Delete,
  Get,
  Injectable,
  Module,
  Param,
  Post,
  Put,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { IsArray, IsBoolean, IsOptional, IsString } from 'class-validator';
import { PrismaService } from '../../prisma/prisma.service';
import { CurrentAuthUser, FirebaseAuthGuard } from '../auth/auth.guards';
import { VerifiedFirebaseToken } from '../auth/firebase-admin.service';

export class UpsertStudentProfileDto {
  @IsString()
  fullName!: string;

  @IsOptional()
  @IsString()
  dateOfBirthIso?: string;

  @IsOptional()
  @IsString()
  domicileStateCode?: string;

  @IsOptional()
  @IsString()
  preferredLangCode?: string;

  @IsOptional()
  @IsString()
  category?: string;

  @IsOptional()
  @IsBoolean()
  notificationsEnabled?: boolean;

  @IsOptional()
  @IsArray()
  @IsString({ each: true })
  examInterests?: string[];
}

export class UpsertApplicationTrackerDto {
  @IsString()
  status!: string;

  @IsOptional()
  @IsString()
  notes?: string;

  @IsOptional()
  @IsArray()
  checklists?: Array<{ label: string; isCompleted: boolean }>;
}

export class RecordConsentDto {
  @IsString()
  consentType!: string;

  @IsBoolean()
  granted!: boolean;
}

@Injectable()
export class UsersService {
  constructor(private readonly prisma: PrismaService) {}

  async ensureUser(authUser: VerifiedFirebaseToken) {
    return this.prisma.user.upsert({
      where: { firebaseUid: authUser.uid },
      update: { email: authUser.email ?? undefined, isActive: true, deletedAt: null },
      create: {
        firebaseUid: authUser.uid,
        email: authUser.email ?? null,
        isActive: true,
      },
    });
  }

  async getMe(authUser: VerifiedFirebaseToken) {
    const user = await this.ensureUser(authUser);
    return this.prisma.user.findUnique({
      where: { id: user.id },
      include: {
        profile: true,
        preferences: true,
        qualifications: true,
        savedRecruitments: {
          include: { recruitment: { include: { authority: true } } },
          orderBy: { savedAt: 'desc' },
        },
        applications: {
          include: { checklists: true, recruitment: { include: { authority: true } } },
          orderBy: { updatedAt: 'desc' },
        },
        consents: { orderBy: { recordedAt: 'desc' }, take: 20 },
      },
    });
  }

  async upsertProfile(authUser: VerifiedFirebaseToken, dto: UpsertStudentProfileDto) {
    const user = await this.ensureUser(authUser);
    const dob = dto.dateOfBirthIso ? new Date(`${dto.dateOfBirthIso}T00:00:00.000Z`) : null;

    const [profile, preferences] = await this.prisma.$transaction([
      this.prisma.userProfile.upsert({
        where: { userId: user.id },
        update: {
          fullName: dto.fullName.trim(),
          dateOfBirth: dob,
          domicileStateCode: dto.domicileStateCode ?? null,
          preferredLangCode: dto.preferredLangCode ?? 'en',
          category: dto.category ?? null,
        },
        create: {
          userId: user.id,
          fullName: dto.fullName.trim(),
          dateOfBirth: dob,
          domicileStateCode: dto.domicileStateCode ?? null,
          preferredLangCode: dto.preferredLangCode ?? 'en',
          category: dto.category ?? null,
        },
      }),
      this.prisma.userPreference.upsert({
        where: { userId: user.id },
        update: {
          notificationsEnabled: dto.notificationsEnabled ?? true,
          examInterests: dto.examInterests ?? [],
        },
        create: {
          userId: user.id,
          notificationsEnabled: dto.notificationsEnabled ?? true,
          examInterests: dto.examInterests ?? [],
        },
      }),
    ]);

    return { profile, preferences };
  }

  async listSavedRecruitments(authUser: VerifiedFirebaseToken) {
    const user = await this.ensureUser(authUser);
    return this.prisma.savedRecruitment.findMany({
      where: { userId: user.id },
      include: { recruitment: { include: { authority: true } } },
      orderBy: { savedAt: 'desc' },
    });
  }

  async saveRecruitment(authUser: VerifiedFirebaseToken, recruitmentId: string) {
    const user = await this.ensureUser(authUser);
    return this.prisma.savedRecruitment.upsert({
      where: { userId_recruitmentId: { userId: user.id, recruitmentId } },
      update: {},
      create: { userId: user.id, recruitmentId },
    });
  }

  async unsaveRecruitment(authUser: VerifiedFirebaseToken, recruitmentId: string) {
    const user = await this.ensureUser(authUser);
    await this.prisma.savedRecruitment.deleteMany({
      where: { userId: user.id, recruitmentId },
    });
    return { removed: true, recruitmentId };
  }

  async upsertApplication(
    authUser: VerifiedFirebaseToken,
    recruitmentId: string,
    dto: UpsertApplicationTrackerDto,
  ) {
    const user = await this.ensureUser(authUser);
    const app = await this.prisma.userApplication.upsert({
      where: { userId_recruitmentId: { userId: user.id, recruitmentId } },
      update: { status: dto.status, notes: dto.notes ?? null },
      create: { userId: user.id, recruitmentId, status: dto.status, notes: dto.notes ?? null },
    });

    if (dto.checklists) {
      await this.prisma.applicationChecklist.deleteMany({ where: { applicationId: app.id } });
      if (dto.checklists.length > 0) {
        await this.prisma.applicationChecklist.createMany({
          data: dto.checklists.map((c) => ({
            applicationId: app.id,
            label: c.label,
            isCompleted: c.isCompleted,
          })),
        });
      }
    }

    return this.prisma.userApplication.findUnique({
      where: { id: app.id },
      include: { checklists: true },
    });
  }

  async recordConsent(authUser: VerifiedFirebaseToken, dto: RecordConsentDto) {
    const user = await this.ensureUser(authUser);
    return this.prisma.userConsent.create({
      data: {
        userId: user.id,
        consentType: dto.consentType,
        granted: dto.granted,
      },
    });
  }

  async exportUserData(authUser: VerifiedFirebaseToken) {
    const data = await this.getMe(authUser);
    return {
      exportedAtIso: new Date().toISOString(),
      note: 'Private Document Vault files remain encrypted locally on your Android device and are not stored on ExamSaathi servers.',
      account: data,
    };
  }

  async deleteAccount(authUser: VerifiedFirebaseToken) {
    const existing = await this.prisma.user.findUnique({
      where: { firebaseUid: authUser.uid },
    });
    if (!existing) {
      return { deleted: true };
    }
    await this.prisma.user.delete({ where: { id: existing.id } });
    return { deleted: true, userId: existing.id };
  }
}

@ApiTags('Users')
@ApiBearerAuth()
@UseGuards(FirebaseAuthGuard)
@Controller('users')
export class UsersController {
  constructor(private readonly service: UsersService) {}

  @Get('me')
  @ApiOperation({ summary: 'Get authenticated student profile, saved jobs, and tracked applications' })
  getMe(@CurrentAuthUser() user: VerifiedFirebaseToken) {
    return this.service.getMe(user);
  }

  @Put('me/profile')
  @ApiOperation({ summary: 'Update student profile and notification preferences' })
  updateProfile(
    @CurrentAuthUser() user: VerifiedFirebaseToken,
    @Body() dto: UpsertStudentProfileDto,
  ) {
    return this.service.upsertProfile(user, dto);
  }

  @Get('me/saved-recruitments')
  @ApiOperation({ summary: 'List saved recruitments' })
  listSaved(@CurrentAuthUser() user: VerifiedFirebaseToken) {
    return this.service.listSavedRecruitments(user);
  }

  @Post('me/saved-recruitments/:recruitmentId')
  @ApiOperation({ summary: 'Save a recruitment' })
  saveRecruitment(
    @CurrentAuthUser() user: VerifiedFirebaseToken,
    @Param('recruitmentId') recruitmentId: string,
  ) {
    return this.service.saveRecruitment(user, recruitmentId);
  }

  @Delete('me/saved-recruitments/:recruitmentId')
  @ApiOperation({ summary: 'Remove a saved recruitment' })
  unsaveRecruitment(
    @CurrentAuthUser() user: VerifiedFirebaseToken,
    @Param('recruitmentId') recruitmentId: string,
  ) {
    return this.service.unsaveRecruitment(user, recruitmentId);
  }

  @Put('me/applications/:recruitmentId')
  @ApiOperation({ summary: 'Update application tracking status, notes, and checklist' })
  upsertApplication(
    @CurrentAuthUser() user: VerifiedFirebaseToken,
    @Param('recruitmentId') recruitmentId: string,
    @Body() dto: UpsertApplicationTrackerDto,
  ) {
    return this.service.upsertApplication(user, recruitmentId, dto);
  }

  @Post('me/consents')
  @ApiOperation({ summary: 'Record explicit user consent choice' })
  recordConsent(
    @CurrentAuthUser() user: VerifiedFirebaseToken,
    @Body() dto: RecordConsentDto,
  ) {
    return this.service.recordConsent(user, dto);
  }

  @Get('me/export')
  @ApiOperation({ summary: 'Export student account metadata (DPDP/privacy data export)' })
  exportData(@CurrentAuthUser() user: VerifiedFirebaseToken) {
    return this.service.exportUserData(user);
  }

  @Delete('me')
  @ApiOperation({ summary: 'Permanently delete student account and associated server records' })
  deleteAccount(@CurrentAuthUser() user: VerifiedFirebaseToken) {
    return this.service.deleteAccount(user);
  }
}

@Module({
  controllers: [UsersController],
  providers: [UsersService],
  exports: [UsersService],
})
export class UsersModule {}
