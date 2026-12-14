import {
  Controller,
  Get,
  Injectable,
  Module,
  NotFoundException,
  Param,
  Query,
} from '@nestjs/common';
import { ApiOperation, ApiQuery, ApiTags } from '@nestjs/swagger';
import { Prisma, VerificationState } from '@prisma/client';
import { Type } from 'class-transformer';
import { IsInt, IsOptional, IsString, Max, Min } from 'class-validator';
import { PrismaService } from '../../prisma/prisma.service';
import { SearchModule, TypesenseSearchService } from '../search/search.module';

export class ListRecruitmentsQueryDto {
  @IsOptional() @IsString() q?: string;
  @IsOptional() @IsString() state?: string;
  @IsOptional() @IsString() authority?: string;
  @IsOptional() @IsString() qualification?: string;
  @IsOptional() @IsString() category?: string;
  @IsOptional() @IsString() examType?: string;
  @IsOptional() @IsString() view?: 'ALL' | 'OPEN' | 'UPCOMING' | 'RECENTLY_ANNOUNCED' | 'POSTPONED' | 'CANCELLED';
  @IsOptional() @Type(() => Number) @IsInt() @Min(14) @Max(70) age?: number;
  @IsOptional() @IsString() closingBefore?: string;
  @IsOptional() @Type(() => Number) @IsInt() @Min(1) page = 1;
  @IsOptional() @Type(() => Number) @IsInt() @Min(1) @Max(50) pageSize = 20;
}

const PUBLIC_STATES: VerificationState[] = [
  VerificationState.VERIFIED,
  VerificationState.PUBLISHED,
];

const RECRUITMENT_INCLUDE = {
  authority: true,
  category: true,
  states: true,
  dates: true,
  vacancyTotals: true,
  qualificationRules: true,
  ageRules: true,
  ageRelaxations: true,
  applicationFees: true,
  selectionStages: { orderBy: { stageOrder: 'asc' as const } },
  examPatterns: true,
  examSyllabi: true,
  officialLinks: true,
  updates: { orderBy: { revision: 'desc' as const } },
} satisfies Prisma.RecruitmentInclude;

type RecruitmentWithRelations = Prisma.RecruitmentGetPayload<{
  include: typeof RECRUITMENT_INCLUDE;
}>;

export function mapRecruitmentToDto(rec: RecruitmentWithRelations) {
  const totalVacancies =
    rec.vacancyTotals.length > 0
      ? rec.vacancyTotals.reduce((acc, v) => acc + v.totalCount, 0)
      : null;

  const qualificationSummary =
    rec.qualificationRules.length > 0
      ? rec.qualificationRules
          .map((q) => (q.requiredStream ? `${q.requiredLevel} (${q.requiredStream})` : q.requiredLevel))
          .join(', ')
      : null;

  const ageRule = rec.ageRules[0];
  const ageLimitSummary = ageRule
    ? `${ageRule.minAgeYears} - ${ageRule.maxAgeYears} years (cutoff ${ageRule.cutoffDate.toISOString().slice(0, 10)})`
    : null;

  const categoryRelaxationsSummary =
    rec.ageRelaxations.length > 0
      ? rec.ageRelaxations.map((r) => `${r.categoryCode}: +${r.relaxationYears} yrs`).join(', ')
      : null;

  const applicationFeeSummary =
    rec.applicationFees.length > 0
      ? rec.applicationFees.map((f) => `${f.categoryLabel}: ₹${f.amountInr}`).join(' | ')
      : null;

  const findDateIso = (type: string) =>
    rec.dates.find((d) => d.dateType === type)?.eventDate.toISOString().slice(0, 10) ?? null;

  const findLink = (type: string) =>
    rec.officialLinks.find((l) => l.linkType === type)?.url ?? null;

  const latestUpdateNote = rec.updates[0]?.summary ?? null;

  return {
    id: rec.id,
    referenceNumber: rec.referenceNumber,
    title: rec.title,
    shortName: rec.shortName ?? null,
    conductingDepartment: rec.conductingDepartment ?? null,
    recruitmentLevel: rec.recruitmentLevel ?? null,
    advertisementNumber: rec.advertisementNumber ?? rec.referenceNumber,
    recruitmentYear: rec.recruitmentYear ?? null,
    authorityId: rec.authorityId,
    authorityName: rec.authority.name,
    authorityCode: rec.authority.code,
    category: rec.category.slug,
    stateCodes: rec.states.map((s) => s.stateCode),
    vacancyCount: totalVacancies,
    qualificationSummary,
    ageLimitSummary,
    categoryRelaxationsSummary,
    applicationFeeSummary,
    salarySummary: rec.salarySummary ?? null,
    applicationMethod: rec.applicationMethod ?? null,
    nationalityReq: rec.nationalityReq ?? null,
    genderRestriction: rec.genderRestriction ?? null,
    physicalStandards: rec.physicalStandards ?? null,
    technicalQualification: rec.technicalQualification ?? null,
    reservationDetails: rec.reservationDetails ?? null,
    requiredDocuments: rec.requiredDocuments ?? [],
    selectionProcedure: rec.selectionStages.map((s) => s.stageName),
    examPatterns: Array.isArray(rec.examPatterns) ? rec.examPatterns : [],
    examSyllabi: Array.isArray(rec.examSyllabi) ? rec.examSyllabi : [],
    openingDateIso: findDateIso('OPENING'),
    closingDateIso: findDateIso('CLOSING'),
    examDateIso: findDateIso('EXAM'),
    admitCardDateIso: findDateIso('ADMIT_CARD'),
    resultDateIso: findDateIso('RESULT'),
    officialNotificationUrl: findLink('NOTIFICATION') ?? findLink('OFFICIAL_NOTIFICATION'),
    officialApplicationUrl: findLink('APPLICATION') ?? findLink('APPLY_ONLINE'),
    verificationStatus: rec.verificationState,
    lifecycleBadge: rec.isCancelled
      ? 'CANCELLED'
      : rec.isPostponed
        ? 'POSTPONED'
        : rec.verificationState,
    isPostponed: Boolean(rec.isPostponed),
    isCancelled: Boolean(rec.isCancelled),
    lastVerifiedAtIso: rec.lastVerifiedAt ? rec.lastVerifiedAt.toISOString() : null,
    revisionNumber: rec.revisionNumber,
    revisionNotes: latestUpdateNote,
    isMachineTranslated: false,
  };
}

@Injectable()
export class RecruitmentService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly searchService: TypesenseSearchService,
  ) {}

  async listPublic(query: ListRecruitmentsQueryDto) {
    const page = query.page ?? 1;
    const pageSize = query.pageSize ?? 20;

    if (query.q?.trim()) {
      const tsHit = await this.searchService.searchIds({
        q: query.q,
        state: query.state,
        authority: query.authority,
        category: query.category,
        page,
        pageSize,
      });
      if (tsHit) {
        if (tsHit.ids.length === 0) {
          return { items: [], page, pageSize, totalCount: 0 };
        }
        const rows = await this.prisma.recruitment.findMany({
          where: {
            id: { in: tsHit.ids },
            verificationState: { in: PUBLIC_STATES },
            deletedAt: null,
          },
          include: RECRUITMENT_INCLUDE,
        });
        return {
          items: rows.map(mapRecruitmentToDto),
          page,
          pageSize,
          totalCount: tsHit.totalCount,
        };
      }
    }

    const where: Prisma.RecruitmentWhereInput = {
      verificationState: { in: PUBLIC_STATES },
      deletedAt: null,
      ...(query.q?.trim()
        ? {
            OR: [
              { title: { contains: query.q.trim(), mode: 'insensitive' } },
              { referenceNumber: { contains: query.q.trim(), mode: 'insensitive' } },
              { authority: { name: { contains: query.q.trim(), mode: 'insensitive' } } },
            ],
          }
        : {}),
      ...(query.state
        ? { states: { some: { stateCode: { in: [query.state.toUpperCase(), 'IN'] } } } }
        : {}),
      ...(query.authority
        ? { authority: { code: query.authority.toUpperCase() } }
        : {}),
      ...(query.category
        ? { category: { slug: query.category.toUpperCase() } }
        : {}),
      ...(query.qualification
        ? {
            qualificationRules: {
              some: { requiredLevel: { contains: query.qualification, mode: 'insensitive' } },
            },
          }
        : {}),
      ...(query.age !== undefined
        ? {
            ageRules: {
              some: {
                minAgeYears: { lte: query.age },
                maxAgeYears: { gte: query.age },
              },
            },
          }
        : {}),
      ...(query.closingBefore
        ? {
            dates: {
              some: {
                dateType: 'CLOSING',
                eventDate: { lte: new Date(query.closingBefore) },
              },
            },
          }
        : {}),
      ...(query.examType
        ? {
            OR: [
              { recruitmentLevel: { equals: query.examType, mode: 'insensitive' } },
              { category: { slug: { equals: query.examType.toUpperCase() } } },
            ],
          }
        : {}),
      ...(query.view === 'OPEN'
        ? {
            isCancelled: false,
            dates: {
              some: {
                dateType: 'CLOSING',
                eventDate: { gte: new Date() },
              },
            },
          }
        : {}),
      ...(query.view === 'UPCOMING'
        ? {
            isCancelled: false,
            dates: {
              some: {
                dateType: { in: ['OPENING', 'EXAM'] },
                eventDate: { gte: new Date() },
              },
            },
          }
        : {}),
      ...(query.view === 'RECENTLY_ANNOUNCED'
        ? {
            publishedAt: { gte: new Date(Date.now() - 14 * 24 * 60 * 60 * 1000) },
          }
        : {}),
      ...(query.view === 'POSTPONED' ? { isPostponed: true } : {}),
      ...(query.view === 'CANCELLED' ? { isCancelled: true } : {}),
    };

    const [rows, totalCount] = await this.prisma.$transaction([
      this.prisma.recruitment.findMany({
        where,
        include: RECRUITMENT_INCLUDE,
        orderBy: [{ publishedAt: 'desc' }, { updatedAt: 'desc' }],
        skip: (page - 1) * pageSize,
        take: pageSize,
      }),
      this.prisma.recruitment.count({ where }),
    ]);

    return {
      items: rows.map(mapRecruitmentToDto),
      page,
      pageSize,
      totalCount,
    };
  }

  async findPublicById(id: string) {
    const rec = await this.prisma.recruitment.findFirst({
      where: {
        id,
        verificationState: { in: PUBLIC_STATES },
        deletedAt: null,
      },
      include: RECRUITMENT_INCLUDE,
    });
    if (!rec) {
      throw new NotFoundException(`Verified recruitment '${id}' not found.`);
    }
    return mapRecruitmentToDto(rec);
  }

  async getDocumentSpecs(recruitmentId: string) {
    const rec = await this.prisma.recruitment.findFirst({
      where: {
        id: recruitmentId,
        verificationState: { in: PUBLIC_STATES },
        deletedAt: null,
      },
      include: { recruitmentDocuments: true },
    });
    if (!rec) {
      throw new NotFoundException(`Verified recruitment '${recruitmentId}' not found.`);
    }
    return rec.recruitmentDocuments.map((doc) => ({
      id: doc.id,
      recruitmentId: doc.recruitmentId,
      documentType: doc.documentType,
      label: doc.label,
      widthPx: doc.widthPx,
      heightPx: doc.heightPx,
      minSizeKb: doc.minSizeKb,
      maxSizeKb: doc.maxSizeKb,
      allowedFormats: doc.allowedFormats,
      backgroundRequirement: doc.backgroundRequirement,
    }));
  }
}

@ApiTags('Recruitments')
@Controller({ path: 'recruitments', version: '1' })
export class RecruitmentController {
  constructor(private readonly recruitmentService: RecruitmentService) {}

  @Get()
  @ApiOperation({ summary: 'Search and filter verified public recruitments' })
  @ApiQuery({ name: 'q', required: false })
  @ApiQuery({ name: 'state', required: false })
  @ApiQuery({ name: 'authority', required: false })
  @ApiQuery({ name: 'qualification', required: false })
  @ApiQuery({ name: 'category', required: false })
  @ApiQuery({ name: 'age', required: false, type: Number })
  @ApiQuery({ name: 'closingBefore', required: false })
  list(@Query() query: ListRecruitmentsQueryDto) {
    return this.recruitmentService.listPublic(query);
  }

  @Get(':id')
  @ApiOperation({ summary: 'Get verified recruitment details by ID' })
  findById(@Param('id') id: string) {
    return this.recruitmentService.findPublicById(id);
  }

  @Get(':id/document-specs')
  @ApiOperation({ summary: 'Get official document photo/signature specs for a recruitment' })
  getDocumentSpecs(@Param('id') id: string) {
    return this.recruitmentService.getDocumentSpecs(id);
  }
}

@Module({
  imports: [SearchModule],
  controllers: [RecruitmentController],
  providers: [RecruitmentService],
  exports: [RecruitmentService],
})
export class RecruitmentModule {}
