import {
  Controller,
  Get,
  Injectable,
  Logger,
  Module,
  OnModuleInit,
  Optional,
  Post,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import Typesense from 'typesense';
import { PrismaService } from '../../prisma/prisma.service';
import { AuditModule, AuditService } from '../audit/audit.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  CurrentAdmin,
  FirebaseAuthGuard,
  RequirePermissions,
} from '../auth/auth.guards';

export interface RecruitmentSearchDoc {
  id: string;
  title: string;
  reference_number: string;
  authority_code: string;
  authority_name: string;
  category: string;
  state_codes: string[];
  qualification_summary?: string;
  closing_at_ts: number;
  vacancy_count: number;
  verification_state: string;
}

export interface NewsSearchDoc {
  id: string;
  title: string;
  summary: string;
  authority_name: string;
  category_slug: string;
  state_code: string;
  published_at_ts: number;
  verification_state: string;
}

@Injectable()
export class TypesenseSearchService implements OnModuleInit {
  private readonly logger = new Logger(TypesenseSearchService.name);
  private client: InstanceType<typeof Typesense.Client> | null = null;
  private readonly feedCacheVersions: Record<string, number> = {
    recruitments: 1,
    news: 1,
    results: 1,
    admit_cards: 1,
    radar: 1,
  };

  constructor(
    @Optional() private readonly prisma?: PrismaService,
    @Optional() private readonly auditService?: AuditService,
  ) {}

  onModuleInit() {
    const apiKey = process.env.TYPESENSE_API_KEY;
    const host = process.env.TYPESENSE_HOST ?? 'localhost';
    const port = Number(process.env.TYPESENSE_PORT ?? 8108);
    const protocol = (process.env.TYPESENSE_PROTOCOL ?? 'http') as 'http' | 'https';

    if (!apiKey) {
      this.logger.warn('TYPESENSE_API_KEY not set; search will fall back to PostgreSQL queries.');
      return;
    }

    this.client = new Typesense.Client({
      nodes: [{ host, port, protocol }],
      apiKey,
      connectionTimeoutSeconds: 3,
    });
  }

  invalidateFeedCache(scope: 'recruitments' | 'news' | 'results' | 'admit_cards' | 'all'): void {
    if (scope === 'all') {
      for (const k of Object.keys(this.feedCacheVersions)) {
        this.feedCacheVersions[k] = (this.feedCacheVersions[k] ?? 1) + 1;
      }
      return;
    }
    this.feedCacheVersions[scope] = (this.feedCacheVersions[scope] ?? 1) + 1;
    this.feedCacheVersions.radar = (this.feedCacheVersions.radar ?? 1) + 1;
  }

  getFeedCacheVersions(): Record<string, number> {
    return { ...this.feedCacheVersions };
  }

  async ensureCollection(): Promise<void> {
    if (!this.client) return;
    try {
      await this.client.collections('recruitments').retrieve();
    } catch {
      try {
        await this.client.collections().create({
          name: 'recruitments',
          fields: [
            { name: 'id', type: 'string' },
            { name: 'title', type: 'string' },
            { name: 'reference_number', type: 'string' },
            { name: 'authority_code', type: 'string', facet: true },
            { name: 'authority_name', type: 'string' },
            { name: 'category', type: 'string', facet: true },
            { name: 'state_codes', type: 'string[]', facet: true },
            { name: 'qualification_summary', type: 'string', optional: true },
            { name: 'closing_at_ts', type: 'int64' },
            { name: 'vacancy_count', type: 'int32' },
            { name: 'verification_state', type: 'string', facet: true },
          ],
          default_sorting_field: 'closing_at_ts',
        });
      } catch (err) {
        this.logger.warn(
          `Typesense collection initialization skipped: ${err instanceof Error ? err.message : 'unavailable'}`,
        );
      }
    }
  }

  async ensureNewsCollection(): Promise<void> {
    if (!this.client) return;
    try {
      await this.client.collections('news_articles').retrieve();
    } catch {
      try {
        await this.client.collections().create({
          name: 'news_articles',
          fields: [
            { name: 'id', type: 'string' },
            { name: 'title', type: 'string' },
            { name: 'summary', type: 'string' },
            { name: 'authority_name', type: 'string', facet: true },
            { name: 'category_slug', type: 'string', facet: true },
            { name: 'state_code', type: 'string', facet: true },
            { name: 'published_at_ts', type: 'int64' },
            { name: 'verification_state', type: 'string', facet: true },
          ],
          default_sorting_field: 'published_at_ts',
        });
      } catch (err) {
        this.logger.warn(
          `Typesense news collection init skipped: ${err instanceof Error ? err.message : 'unavailable'}`,
        );
      }
    }
  }

  async upsertRecruitment(doc: RecruitmentSearchDoc): Promise<void> {
    this.invalidateFeedCache('recruitments');
    if (!this.client) return;
    try {
      await this.ensureCollection();
      await this.client.collections('recruitments').documents().upsert(doc);
    } catch (err) {
      this.logger.warn(
        `Typesense upsert skipped for ${doc.id}: ${err instanceof Error ? err.message : 'unavailable'}`,
      );
      await this.recordIndexingAlert(`Recruitment indexing failed for ${doc.id}`, err);
    }
  }

  async upsertNewsArticle(doc: NewsSearchDoc): Promise<void> {
    this.invalidateFeedCache('news');
    if (!this.client) return;
    try {
      await this.ensureNewsCollection();
      await this.client.collections('news_articles').documents().upsert(doc);
    } catch (err) {
      this.logger.warn(
        `Typesense news upsert skipped for ${doc.id}: ${err instanceof Error ? err.message : 'unavailable'}`,
      );
      await this.recordIndexingAlert(`News indexing failed for ${doc.id}`, err);
    }
  }

  async removeRecruitment(id: string): Promise<void> {
    this.invalidateFeedCache('recruitments');
    if (!this.client) return;
    try {
      await this.client.collections('recruitments').documents(id).delete();
    } catch {
      // Ignore if not indexed
    }
  }

  async getIndexStatus() {
    const [dbRecruitments, dbNews] = this.prisma
      ? await Promise.all([
          this.prisma.recruitment.count({
            where: { deletedAt: null, verificationState: { in: ['VERIFIED', 'PUBLISHED'] } },
          }),
          this.prisma.newsArticle.count({
            where: { deletedAt: null, verificationState: { in: ['VERIFIED', 'PUBLISHED'] } },
          }),
        ])
      : [0, 0];

    if (!this.client) {
      return {
        configured: false,
        status: 'POSTGRES_FALLBACK',
        dbVerifiedRecruitments: dbRecruitments,
        dbVerifiedNews: dbNews,
        collections: [],
        feedCacheVersions: this.getFeedCacheVersions(),
      };
    }

    const collections: Array<{ name: string; numDocuments: number }> = [];
    for (const name of ['recruitments', 'news_articles']) {
      try {
        const info = await this.client.collections(name).retrieve();
        collections.push({ name, numDocuments: info.num_documents ?? 0 });
      } catch {
        collections.push({ name, numDocuments: 0 });
      }
    }

    return {
      configured: true,
      status: 'CONNECTED',
      dbVerifiedRecruitments: dbRecruitments,
      dbVerifiedNews: dbNews,
      collections,
      feedCacheVersions: this.getFeedCacheVersions(),
    };
  }

  async reindexAllVerifiedContent(adminId?: string) {
    if (!this.prisma) {
      return { indexedRecruitments: 0, indexedNews: 0, configured: Boolean(this.client) };
    }

    const [recruitments, articles] = await Promise.all([
      this.prisma.recruitment.findMany({
        where: { deletedAt: null, verificationState: { in: ['VERIFIED', 'PUBLISHED'] } },
        include: {
          authority: true,
          category: true,
          states: true,
          vacancyTotals: true,
          dates: true,
          qualificationRules: true,
        },
        take: 500,
      }),
      this.prisma.newsArticle.findMany({
        where: { deletedAt: null, verificationState: { in: ['VERIFIED', 'PUBLISHED'] } },
        include: { category: true, source: true },
        take: 500,
      }),
    ]);

    for (const r of recruitments) {
      const closing = r.dates.find((d) => d.dateType === 'CLOSING')?.eventDate;
      await this.upsertRecruitment({
        id: r.id,
        title: r.title,
        reference_number: r.referenceNumber,
        authority_code: r.authority.code,
        authority_name: r.authority.name,
        category: r.category.slug,
        state_codes: r.states.map((s) => s.stateCode),
        qualification_summary: r.qualificationRules.map((q) => q.requiredLevel).join(', '),
        closing_at_ts: closing ? Math.floor(closing.getTime() / 1000) : 0,
        vacancy_count: r.vacancyTotals.reduce((a, b) => a + b.totalCount, 0),
        verification_state: r.verificationState,
      });
    }

    for (const a of articles) {
      await this.upsertNewsArticle({
        id: a.id,
        title: a.title,
        summary: a.summary,
        authority_name: a.source.name,
        category_slug: a.category.slug,
        state_code: a.stateCode,
        published_at_ts: Math.floor(a.publishedAt.getTime() / 1000),
        verification_state: a.verificationState,
      });
    }

    this.invalidateFeedCache('all');
    if (adminId) {
      await this.auditService?.record({
        adminId,
        action: 'SEARCH_INDEX_REBUILT',
        entityType: 'SearchIndex',
        entityId: 'typesense',
        metadata: { indexedRecruitments: recruitments.length, indexedNews: articles.length },
      });
    }

    return {
      configured: Boolean(this.client),
      indexedRecruitments: recruitments.length,
      indexedNews: articles.length,
      feedCacheVersions: this.getFeedCacheVersions(),
    };
  }

  async searchIds(params: {
    q: string;
    state?: string;
    authority?: string;
    category?: string;
    page: number;
    pageSize: number;
  }): Promise<{ ids: string[]; totalCount: number } | null> {
    if (!this.client || !params.q.trim()) return null;

    const filters: string[] = ['verification_state:=[VERIFIED,PUBLISHED]'];
    if (params.state) filters.push(`state_codes:=${params.state}`);
    if (params.authority) filters.push(`authority_code:=${params.authority}`);
    if (params.category) filters.push(`category:=${params.category}`);

    try {
      const response = await this.client.collections('recruitments').documents().search({
        q: params.q.trim(),
        query_by: 'title,reference_number,authority_name,qualification_summary',
        filter_by: filters.join(' && '),
        page: params.page,
        per_page: params.pageSize,
      });

      const ids = (response.hits ?? [])
        .map((h) => (h.document as { id?: string } | undefined)?.id)
        .filter((id): id is string => Boolean(id));
      return {
        ids,
        totalCount: response.found ?? ids.length,
      };
    } catch (err) {
      this.logger.warn(
        `Typesense query failed; falling back to PostgreSQL: ${err instanceof Error ? err.message : 'error'}`,
      );
      return null;
    }
  }

  private async recordIndexingAlert(summary: string, err: unknown) {
    if (!this.prisma) return;
    try {
      await this.prisma.adminAlert.create({
        data: {
          severity: 'WARNING',
          category: 'SEARCH_INDEXING_FAILURE',
          message: `${summary}: ${err instanceof Error ? err.message : String(err)}`.slice(0, 350),
        },
      });
    } catch {
      // Never block primary flow on alert insert
    }
  }
}

@ApiTags('Search Index Management')
@ApiBearerAuth()
@UseGuards(FirebaseAuthGuard, AdminRbacGuard)
@Controller('search/admin')
export class SearchAdminController {
  constructor(private readonly searchService: TypesenseSearchService) {}

  @Get('status')
  @RequirePermissions('recruitment:read')
  @ApiOperation({ summary: 'Inspect Typesense search index status and feed cache versions' })
  status() {
    return this.searchService.getIndexStatus();
  }

  @Post('reindex')
  @RequirePermissions('recruitment:verify')
  @ApiOperation({ summary: 'Re-index all verified recruitments and news articles into Typesense' })
  reindex(@CurrentAdmin() admin: AuthenticatedAdmin) {
    return this.searchService.reindexAllVerifiedContent(admin.id);
  }
}

@Module({
  imports: [AuditModule],
  controllers: [SearchAdminController],
  providers: [TypesenseSearchService],
  exports: [TypesenseSearchService],
})
export class SearchModule {}
