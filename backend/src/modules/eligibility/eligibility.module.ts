import { Body, Controller, Injectable, Module, NotFoundException, Post } from '@nestjs/common';
import { ApiOperation, ApiTags } from '@nestjs/swagger';
import { IsArray, IsNumber, IsObject, IsOptional, IsString } from 'class-validator';
import { PrismaService } from '../../prisma/prisma.service';
import {
  EligibilityInput,
  EligibilityResult,
  EligibilityRuleSet,
  evaluateDeterministicEligibility,
  inferQualificationLevel,
  ReservationCategory,
} from './eligibility.engine';

export class EvaluateEligibilityDto {
  @IsOptional()
  @IsString()
  recruitmentId?: string;

  @IsOptional()
  @IsString()
  dateOfBirthIso?: string;

  @IsOptional()
  @IsString()
  highestQualification?: string;

  @IsOptional()
  @IsArray()
  @IsString({ each: true })
  qualifications?: string[];

  @IsOptional()
  @IsArray()
  @IsString({ each: true })
  subjects?: string[];

  @IsOptional()
  @IsNumber()
  marksPercentage?: number;

  @IsOptional()
  @IsString()
  qualificationCompletedDateIso?: string;

  @IsOptional()
  @IsString()
  category?: ReservationCategory;

  @IsOptional()
  @IsString()
  domicileStateCode?: string;

  @IsOptional()
  @IsNumber()
  experienceYears?: number;

  @IsOptional()
  @IsObject()
  confirmedConditions?: Record<string, boolean>;

  @IsOptional()
  @IsObject()
  customRules?: Omit<EligibilityRuleSet, 'recruitmentId'>;
}

@Injectable()
export class EligibilityService {
  constructor(private readonly prisma: PrismaService) {}

  async evaluate(dto: EvaluateEligibilityDto): Promise<EligibilityResult> {
    const input: EligibilityInput = {
      dateOfBirthIso: dto.dateOfBirthIso,
      highestQualification: dto.highestQualification,
      qualifications: dto.qualifications,
      subjects: dto.subjects,
      marksPercentage: dto.marksPercentage,
      qualificationCompletedDateIso: dto.qualificationCompletedDateIso,
      category: dto.category,
      domicileStateCode: dto.domicileStateCode,
      experienceYears: dto.experienceYears,
      confirmedConditions: dto.confirmedConditions,
    };

    if (dto.recruitmentId && dto.recruitmentId !== 'custom-check') {
      const rec = await this.prisma.recruitment.findFirst({
        where: {
          id: dto.recruitmentId,
          deletedAt: null,
          verificationState: { in: ['VERIFIED', 'PUBLISHED'] },
        },
        include: {
          ageRules: true,
          ageRelaxations: true,
          qualificationRules: true,
          eligibilityRules: true,
          states: true,
          officialLinks: true,
        },
      });

      if (!rec) {
        throw new NotFoundException('Verified recruitment not found for eligibility evaluation.');
      }

      const ageRule = rec.ageRules[0];
      const qualRule = rec.qualificationRules[0];
      const eligRule = rec.eligibilityRules[0];
      const relaxations: Partial<Record<ReservationCategory, number>> = {};
      for (const rel of rec.ageRelaxations) {
        const key = rel.categoryCode.toUpperCase() as ReservationCategory;
        relaxations[key] = rel.relaxationYears;
      }

      const notificationLink =
        rec.officialLinks.find((l) => l.linkType === 'NOTIFICATION')?.url ??
        rec.officialLinks[0]?.url ??
        null;

      const cutoffDate =
        ageRule?.cutoffDate?.toISOString().slice(0, 10) ??
        eligRule?.cutoffDate?.toISOString().slice(0, 10) ??
        null;

      const requiredDomicile = eligRule?.domicileState
        ? [eligRule.domicileState]
        : rec.states.map((s) => s.stateCode).filter((code) => code !== 'IN');

      const rules: EligibilityRuleSet = {
        recruitmentId: rec.id,
        sourceNotificationUrl: notificationLink,
        cutoffDateIso: cutoffDate,
        minAgeYears: ageRule?.minAgeYears ?? null,
        maxAgeYears: ageRule?.maxAgeYears ?? null,
        categoryAgeRelaxations: relaxations,
        requiredQualificationLevel: inferQualificationLevel(qualRule?.requiredLevel),
        requiredQualificationKeywords: qualRule?.requiredStream ? [qualRule.requiredStream] : [],
        minMarksPercentage: qualRule?.minPercentage ?? null,
        qualificationCompletionCutoffIso:
          qualRule?.completionDate?.toISOString().slice(0, 10) ?? cutoffDate,
        requiredDomicileStates: requiredDomicile,
        otherStatedConditions: [
          ...(eligRule?.experienceReq ? [`Experience: ${eligRule.experienceReq}`] : []),
          ...(eligRule?.otherNotes ? [eligRule.otherNotes] : []),
        ],
      };

      return evaluateDeterministicEligibility(input, rules);
    }

    const customRules: EligibilityRuleSet = {
      recruitmentId: 'custom-check',
      ...(dto.customRules ?? {}),
    };
    return evaluateDeterministicEligibility(input, customRules);
  }
}

@ApiTags('Eligibility')
@Controller('eligibility')
export class EligibilityController {
  constructor(private readonly service: EligibilityService) {}

  @Post('evaluate')
  @ApiOperation({
    summary: 'Evaluate candidate eligibility deterministically (informational guidance only)',
  })
  evaluate(@Body() dto: EvaluateEligibilityDto) {
    return this.service.evaluate(dto);
  }
}

@Module({
  controllers: [EligibilityController],
  providers: [EligibilityService],
  exports: [EligibilityService],
})
export class EligibilityModule {}
