import { Controller, Get, Injectable, Module, Query } from '@nestjs/common';
import { ApiOperation, ApiQuery, ApiTags } from '@nestjs/swagger';
import { Prisma } from '@prisma/client';
import { PrismaService } from '../../prisma/prisma.service';

export interface PublicNewsNoticeDto {
  id: string;
  type: string;
  title: string;
  summary: string;
  authorityName: string;
  stateCode: string;
  sourceUrl: string;
  publishedAtIso: string;
  retrievedAtIso: string;
  verificationStatus: string;
  revisionNumber: number;
  relatedRecruitmentId: string | null;
  isMachineTranslated: boolean;
}

@Injectable()
export class NewsService {
  constructor(private readonly prisma: PrismaService) {}

  async listNotices(params: {
    type?: string;
    state?: string;
    q?: string;
    page?: number;
    pageSize?: number;
  }) {
    const page = Math.max(1, Number(params.page) || 1);
    const pageSize = Math.min(50, Math.max(1, Number(params.pageSize) || 20));
    const where: Prisma.NewsArticleWhereInput = {
      deletedAt: null,
      verificationState: { in: ['VERIFIED', 'PUBLISHED'] },
    };

    if (params.type && params.type.trim()) {
      where.category = {
        slug: { equals: params.type.trim().toLowerCase(), mode: 'insensitive' },
      };
    }

    if (params.state && params.state.trim() && params.state.toUpperCase() !== 'IN') {
      where.stateCode = { in: ['IN', params.state.trim().toUpperCase()] };
    }

    if (params.q && params.q.trim()) {
      const q = params.q.trim();
      where.OR = [
        { title: { contains: q, mode: 'insensitive' } },
        { summary: { contains: q, mode: 'insensitive' } },
      ];
    }

    const [rows, totalCount] = await Promise.all([
      this.prisma.newsArticle.findMany({
        where,
        include: { category: true, source: true },
        orderBy: { publishedAt: 'desc' },
        skip: (page - 1) * pageSize,
        take: pageSize,
      }),
      this.prisma.newsArticle.count({ where }),
    ]);

    const items: PublicNewsNoticeDto[] = rows.map((row) => ({
      id: row.id,
      type: row.category.slug.toUpperCase(),
      title: row.title,
      summary: row.summary,
      authorityName: row.source.name,
      stateCode: row.stateCode,
      sourceUrl: row.sourceUrl,
      publishedAtIso: row.publishedAt.toISOString(),
      retrievedAtIso: row.retrievedAt.toISOString(),
      verificationStatus: row.verificationState,
      revisionNumber: row.revisionNumber,
      relatedRecruitmentId: null,
      isMachineTranslated: false,
    }));

    return { items, page, pageSize, totalCount };
  }
}

@ApiTags('News')
@Controller('news')
export class NewsController {
  constructor(private readonly service: NewsService) {}

  @Get()
  @ApiOperation({ summary: 'List verified government recruitment news and official notices' })
  @ApiQuery({ name: 'type', required: false })
  @ApiQuery({ name: 'state', required: false })
  @ApiQuery({ name: 'q', required: false })
  list(
    @Query('type') type?: string,
    @Query('state') state?: string,
    @Query('q') q?: string,
    @Query('page') page?: string,
    @Query('pageSize') pageSize?: string,
  ) {
    return this.service.listNotices({
      type,
      state,
      q,
      page: page ? Number(page) : 1,
      pageSize: pageSize ? Number(pageSize) : 20,
    });
  }
}

@Module({
  controllers: [NewsController],
  providers: [NewsService],
  exports: [NewsService],
})
export class NewsModule {}
