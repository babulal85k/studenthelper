import {
  BadRequestException,
  Body,
  Controller,
  Get,
  Injectable,
  Module,
  NotFoundException,
  Param,
  Post,
  Query,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiQuery, ApiTags } from '@nestjs/swagger';
import { IsBoolean, IsIn, IsOptional, IsString } from 'class-validator';
import { PrismaService } from '../../prisma/prisma.service';
import { AuditModule, AuditService } from '../audit/audit.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  CurrentAdmin,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';

export const SUPPORTED_LANGUAGES = [
  { code: 'en', englishName: 'English', nativeName: 'English', isRtl: false },
  { code: 'hi', englishName: 'Hindi', nativeName: 'हिन्दी', isRtl: false },
  { code: 'hne', englishName: 'Chhattisgarhi', nativeName: 'छत्तीसगढ़ी', isRtl: false },
  { code: 'mr', englishName: 'Marathi', nativeName: 'मराठी', isRtl: false },
  { code: 'gu', englishName: 'Gujarati', nativeName: 'ગુજરાતી', isRtl: false },
  { code: 'pa', englishName: 'Punjabi', nativeName: 'ਪੰਜਾਬੀ', isRtl: false },
  { code: 'bn', englishName: 'Bengali', nativeName: 'বাংলা', isRtl: false },
  { code: 'or', englishName: 'Odia', nativeName: 'ଓଡ଼ିଆ', isRtl: false },
  { code: 'as', englishName: 'Assamese', nativeName: 'অসমীয়া', isRtl: false },
  { code: 'ur', englishName: 'Urdu', nativeName: 'اردو', isRtl: true },
  { code: 'ta', englishName: 'Tamil', nativeName: 'தமிழ்', isRtl: false },
  { code: 'te', englishName: 'Telugu', nativeName: 'తెలుగు', isRtl: false },
  { code: 'kn', englishName: 'Kannada', nativeName: 'ಕನ್ನಡ', isRtl: false },
  { code: 'ml', englishName: 'Malayalam', nativeName: 'മലയാളം', isRtl: false },
] as const;

const LANGUAGE_CODES = SUPPORTED_LANGUAGES.map((l) => l.code);

const INDIC_DIGIT_BASES = [
  0x0966, // Devanagari (hi, mr, hne)
  0x09e6, // Bengali / Assamese
  0x0a66, // Gurmukhi (pa)
  0x0ae6, // Gujarati
  0x0b66, // Odia
  0x0be6, // Tamil
  0x0c66, // Telugu
  0x0ce6, // Kannada
  0x0d66, // Malayalam
  0x0660, // Arabic-Indic
  0x06f0, // Extended Arabic-Indic (Urdu)
];

export function normalizeDigitsToAscii(text: string): string {
  let out = '';
  for (const ch of text) {
    const code = ch.charCodeAt(0);
    let mapped: string | null = null;
    for (const base of INDIC_DIGIT_BASES) {
      if (code >= base && code <= base + 9) {
        mapped = String(code - base);
        break;
      }
    }
    out += mapped ?? ch;
  }
  return out;
}

export function extractNormalizedNumericTokens(text: string): string[] {
  const normalized = normalizeDigitsToAscii(text);
  const matches = normalized.match(/\d+(?:\.\d+)?/g) ?? [];
  return matches.sort();
}

/**
 * Enforces the critical multilingual invariant:
 * Numeric eligibility values (age limits, marks %, fees, dates, vacancy counts)
 * must never be altered during translation.
 */
export function assertNumericTokensPreserved(sourceText: string, translatedText: string): void {
  const sourceNums = extractNormalizedNumericTokens(sourceText);
  if (sourceNums.length === 0) return;

  const translatedNums = extractNormalizedNumericTokens(translatedText);
  const sourceCounts = new Map<string, number>();
  for (const n of sourceNums) sourceCounts.set(n, (sourceCounts.get(n) ?? 0) + 1);

  const translatedCounts = new Map<string, number>();
  for (const n of translatedNums) translatedCounts.set(n, (translatedCounts.get(n) ?? 0) + 1);

  for (const [num, expectedCount] of sourceCounts.entries()) {
    const actualCount = translatedCounts.get(num) ?? 0;
    if (actualCount < expectedCount) {
      throw new BadRequestException(
        `Numeric eligibility invariant violated: numeric value '${num}' from source text was altered or missing in translation.`,
      );
    }
  }
}

export class UpsertTranslationDto {
  @IsIn(['RECRUITMENT', 'NEWS_ARTICLE', 'EXAM_EVENT'])
  entityType!: string;

  @IsString()
  entityId!: string;

  @IsString()
  fieldName!: string;

  @IsIn(LANGUAGE_CODES)
  languageCode!: string;

  @IsString()
  translatedText!: string;

  @IsOptional()
  @IsString()
  sourceText?: string;

  @IsOptional()
  @IsBoolean()
  isMachineTranslated?: boolean;
}

@Injectable()
export class TranslationService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly auditService: AuditService,
  ) {}

  listLanguages() {
    return SUPPORTED_LANGUAGES;
  }

  async getTranslations(entityType: string, entityId: string, languageCode?: string) {
    return this.prisma.translation.findMany({
      where: {
        entityType: entityType.toUpperCase(),
        entityId,
        ...(languageCode ? { languageCode } : {}),
      },
      orderBy: [{ languageCode: 'asc' }, { fieldName: 'asc' }],
    });
  }

  async upsertTranslation(dto: UpsertTranslationDto, actorAdminId: string) {
    if (!dto.translatedText.trim()) {
      throw new BadRequestException('translatedText must not be blank.');
    }
    if (dto.sourceText) {
      assertNumericTokensPreserved(dto.sourceText, dto.translatedText);
    }

    const isMachine = dto.isMachineTranslated ?? true;
    const saved = await this.prisma.translation.upsert({
      where: {
        entityType_entityId_fieldName_languageCode: {
          entityType: dto.entityType.toUpperCase(),
          entityId: dto.entityId,
          fieldName: dto.fieldName,
          languageCode: dto.languageCode,
        },
      },
      update: {
        translatedText: dto.translatedText.trim(),
        isMachineTranslated: isMachine,
        humanReviewedBy: isMachine ? null : actorAdminId,
      },
      create: {
        entityType: dto.entityType.toUpperCase(),
        entityId: dto.entityId,
        fieldName: dto.fieldName,
        languageCode: dto.languageCode,
        translatedText: dto.translatedText.trim(),
        isMachineTranslated: isMachine,
        humanReviewedBy: isMachine ? null : actorAdminId,
      },
    });

    await this.auditService.record({
      adminId: actorAdminId,
      action: 'UPSERT_TRANSLATION',
      entityType: saved.entityType,
      entityId: saved.entityId,
      metadata: {
        fieldName: saved.fieldName,
        languageCode: saved.languageCode,
        isMachineTranslated: saved.isMachineTranslated,
      },
    });

    return saved;
  }

  async approveHumanReview(translationId: string, actorAdminId: string) {
    const existing = await this.prisma.translation.findUnique({ where: { id: translationId } });
    if (!existing) {
      throw new NotFoundException('Translation entry not found.');
    }

    const updated = await this.prisma.translation.update({
      where: { id: translationId },
      data: {
        isMachineTranslated: false,
        humanReviewedBy: actorAdminId,
      },
    });

    await this.auditService.record({
      adminId: actorAdminId,
      action: 'APPROVE_TRANSLATION',
      entityType: updated.entityType,
      entityId: updated.entityId,
      metadata: { translationId, languageCode: updated.languageCode },
    });

    return updated;
  }
}

@ApiTags('Translations & Languages')
@Controller('translations')
export class TranslationController {
  constructor(private readonly service: TranslationService) {}

  @Get('languages')
  @ApiOperation({ summary: 'List all 14 supported Indian languages with RTL metadata' })
  listLanguages() {
    return this.service.listLanguages();
  }

  @Get(':entityType/:entityId')
  @ApiOperation({ summary: 'Fetch localized fields for a recruitment or notice with machine-translation flags' })
  @ApiQuery({ name: 'lang', required: false })
  getEntityTranslations(
    @Param('entityType') entityType: string,
    @Param('entityId') entityId: string,
    @Query('lang') lang?: string,
  ) {
    return this.service.getTranslations(entityType, entityId, lang);
  }

  @Post()
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('translations:write')
  @ApiOperation({ summary: 'Create or update translation (enforces numeric eligibility preservation)' })
  upsertTranslation(
    @Body() dto: UpsertTranslationDto,
    @CurrentAdmin() admin: AuthenticatedAdmin,
  ) {
    return this.service.upsertTranslation(dto, admin.id);
  }

  @Post(':id/approve')
  @ApiBearerAuth()
  @UseGuards(FirebaseAuthGuard, AdminRbacGuard)
  @RequirePermissions('translations:approve')
  @ApiOperation({ summary: 'Mark a machine translation as human-reviewed' })
  approve(@Param('id') id: string, @CurrentAdmin() admin: AuthenticatedAdmin) {
    return this.service.approveHumanReview(id, admin.id);
  }
}

@Module({
  imports: [AuditModule],
  controllers: [TranslationController],
  providers: [TranslationService],
  exports: [TranslationService],
})
export class TranslationModule {}
