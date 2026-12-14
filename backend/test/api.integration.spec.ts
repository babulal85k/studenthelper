import { INestApplication, ValidationPipe, VersioningType } from '@nestjs/common';
import { Test } from '@nestjs/testing';
import * as request from 'supertest';
import { GlobalHttpExceptionFilter } from '../src/common/http-exception.filter';
import { RequestTracingInterceptor } from '../src/common/request-tracing.interceptor';
import { HealthController } from '../src/health/health.controller';
import { AdminRbacGuard, FirebaseAuthGuard } from '../src/modules/auth/auth.guards';
import { FirebaseAdminService } from '../src/modules/auth/firebase-admin.service';
import { AuthorityController, AuthorityService } from '../src/modules/authority/authority.module';
import { RecruitmentController, RecruitmentService } from '../src/modules/recruitment/recruitment.module';
import { TypesenseSearchService } from '../src/modules/search/search.module';
import { SourcesController, SourcesService } from '../src/modules/sources/sources.module';
import { StatesController, StatesService } from '../src/modules/states/states.module';
import { PrismaService } from '../src/prisma/prisma.service';

describe('ExamSaathi v1 REST API Integration (HTTP + ValidationPipe + RBAC)', () => {
  let app: INestApplication;

  const mockPrisma = {
    $queryRaw: jest.fn().mockResolvedValue([{ '?column?': 1 }]),
    $transaction: jest.fn().mockResolvedValue([[], 0]),
    state: {
      findMany: jest.fn().mockResolvedValue([
        { code: 'IN', name: 'Central Government (All India)', isUnionTerritory: false },
        { code: 'CG', name: 'Chhattisgarh', isUnionTerritory: false },
      ]),
    },
    recruitmentAuthority: {
      findMany: jest.fn().mockResolvedValue([
        {
          id: 'auth-1',
          code: 'UPSC',
          name: 'Union Public Service Commission',
          category: 'UPSC',
          stateCode: 'IN',
          officialWebsiteUrl: 'https://upsc.gov.in',
        },
      ]),
    },
    recruitment: {
      findMany: jest.fn().mockResolvedValue([]),
      count: jest.fn().mockResolvedValue(0),
      findFirst: jest.fn().mockResolvedValue(null),
    },
    source: {
      findMany: jest.fn().mockResolvedValue([]),
    },
    adminUser: {
      findUnique: jest.fn().mockResolvedValue({
        id: 'admin-1',
        firebaseUid: 'test-admin-uid',
        email: 'admin@examsaathi.in',
        displayName: 'Test Admin',
        isActive: true,
        role: { name: 'SUPER_ADMIN', permissions: [{ permission: '*' }] },
      }),
    },
  } as unknown as PrismaService;

  const mockFirebaseAdmin = {
    verifyIdToken: jest.fn().mockImplementation(async (token: string) => {
      if (token === 'valid-admin-token') {
        return { uid: 'test-admin-uid', email: 'admin@examsaathi.in' };
      }
      throw new Error('invalid');
    }),
  } as unknown as FirebaseAdminService;

  beforeAll(async () => {
    const moduleRef = await Test.createTestingModule({
      controllers: [
        HealthController,
        StatesController,
        AuthorityController,
        RecruitmentController,
        SourcesController,
      ],
      providers: [
        StatesService,
        AuthorityService,
        RecruitmentService,
        SourcesService,
        FirebaseAuthGuard,
        AdminRbacGuard,
        { provide: FirebaseAdminService, useValue: mockFirebaseAdmin },
        { provide: TypesenseSearchService, useValue: { searchIds: jest.fn().mockResolvedValue(null) } },
        { provide: PrismaService, useValue: mockPrisma },
      ],
    }).compile();

    app = moduleRef.createNestApplication();
    app.setGlobalPrefix('api');
    app.enableVersioning({ type: VersioningType.URI, defaultVersion: '1' });
    app.useGlobalPipes(
      new ValidationPipe({ whitelist: true, forbidNonWhitelisted: true, transform: true }),
    );
    app.useGlobalFilters(new GlobalHttpExceptionFilter());
    app.useGlobalInterceptors(new RequestTracingInterceptor());
    await app.init();
  });

  afterAll(async () => {
    await app.close();
  });

  it('GET /api/v1/health returns connected status and x-request-id tracing header', async () => {
    const res = await request(app.getHttpServer()).get('/api/v1/health').expect(200);
    expect(res.body.status).toBe('ok');
    expect(res.body.database).toBe('connected');
    expect(res.headers['x-request-id']).toBeDefined();
  });

  it('GET /api/v1/states and /api/v1/authorities return seeded reference data', async () => {
    const statesRes = await request(app.getHttpServer()).get('/api/v1/states').expect(200);
    expect(statesRes.body).toHaveLength(2);

    const authRes = await request(app.getHttpServer()).get('/api/v1/authorities').expect(200);
    expect(authRes.body[0].code).toBe('UPSC');
  });

  it('GET /api/v1/recruitments validates DTO bounds and rejects invalid age', async () => {
    await request(app.getHttpServer()).get('/api/v1/recruitments?age=5').expect(400);
    const ok = await request(app.getHttpServer())
      .get('/api/v1/recruitments?state=CG&page=1&pageSize=10')
      .expect(200);
    expect(ok.body).toEqual({ items: [], page: 1, pageSize: 10, totalCount: 0 });
  });

  it('POST /api/v1/sources/manual-upload requires Bearer token (401) and rejects non-HTTPS URLs (400)', async () => {
    await request(app.getHttpServer())
      .post('/api/v1/sources/manual-upload')
      .send({
        authorityCode: 'UPSC',
        categorySlug: 'UPSC',
        referenceNumber: 'REF-2026',
        title: 'Unauthenticated Upload',
        noticeUrl: 'https://upsc.gov.in/notice.pdf',
      })
      .expect(401);

    await request(app.getHttpServer())
      .post('/api/v1/sources/manual-upload')
      .set('Authorization', 'Bearer valid-admin-token')
      .send({
        authorityCode: 'UPSC',
        categorySlug: 'UPSC',
        referenceNumber: 'REF-2026',
        title: 'Invalid HTTP Notice',
        noticeUrl: 'http://insecure.gov.in/notice.pdf',
      })
      .expect(400);
  });
});
