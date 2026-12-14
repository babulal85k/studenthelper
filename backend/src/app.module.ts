import { Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';
import { APP_GUARD, APP_INTERCEPTOR } from '@nestjs/core';
import { ThrottlerGuard, ThrottlerModule } from '@nestjs/throttler';
import { IdempotencyInterceptor } from './common/idempotency.interceptor';
import { RequestTracingInterceptor } from './common/request-tracing.interceptor';
import { HealthController } from './health/health.controller';
import { AdminModule } from './modules/admin/admin.module';
import { AdmitCardsModule } from './modules/admit-cards/admit-cards.module';
import { AdvertisingModule } from './modules/advertising/advertising.module';
import { AiExtractionModule } from './modules/ai-extraction/ai-extraction.module';
import { AnalyticsModule } from './modules/analytics/analytics.module';
import { AssistantModule } from './modules/assistant/assistant.module';
import { AuditModule } from './modules/audit/audit.module';
import { AuthModule } from './modules/auth/auth.module';
import { AppCheckGuard, OriginCsrfGuard } from './modules/auth/security.guards';
import { AuthorityModule } from './modules/authority/authority.module';
import { CalendarModule } from './modules/calendar/calendar.module';
import { CollectorsModule } from './modules/collectors/collectors.module';
import { DeduplicationModule } from './modules/deduplication/deduplication.module';
import { DocumentsIngestionModule } from './modules/documents-ingestion/documents-ingestion.module';
import { DocumentsModule } from './modules/domain.modules';
import { EligibilityModule } from './modules/eligibility/eligibility.module';
import { ExamDiscoveryModule } from './modules/exam-discovery/exam-discovery.module';
import { FirestoreSyncModule } from './modules/firestore-sync/firestore-sync.module';
import { NewsModule } from './modules/news/news.module';
import { NotificationsModule } from './modules/notifications/notifications.module';
import { RadarModule } from './modules/radar/radar.module';
import { RecruitmentModule } from './modules/recruitment/recruitment.module';
import { ResultsModule } from './modules/results/results.module';
import { SearchModule } from './modules/search/search.module';
import { SourcesModule } from './modules/sources/sources.module';
import { StatesModule } from './modules/states/states.module';
import { SupportModule } from './modules/support/support.module';
import { TranslationModule } from './modules/translation/translation.module';
import { UsersModule } from './modules/users/users.module';
import { VerificationModule } from './modules/verification/verification.module';
import { PrismaModule } from './prisma/prisma.module';

@Module({
  imports: [
    ConfigModule.forRoot({ isGlobal: true }),
    ThrottlerModule.forRoot([
      {
        ttl: 60_000,
        limit: 120,
      },
    ]),
    PrismaModule,
    AuthModule,
    UsersModule,
    RecruitmentModule,
    AuthorityModule,
    StatesModule,
    EligibilityModule,
    DocumentsModule,
    NewsModule,
    ResultsModule,
    AdmitCardsModule,
    RadarModule,
    FirestoreSyncModule,
    CalendarModule,
    NotificationsModule,
    SourcesModule,
    CollectorsModule,
    DocumentsIngestionModule,
    AiExtractionModule,
    DeduplicationModule,
    VerificationModule,
    ExamDiscoveryModule,
    SearchModule,
    TranslationModule,
    AdvertisingModule,
    AnalyticsModule,
    AdminModule,
    AssistantModule,
    AuditModule,
    SupportModule,
  ],
  controllers: [HealthController],
  providers: [
    { provide: APP_GUARD, useClass: ThrottlerGuard },
    { provide: APP_GUARD, useClass: OriginCsrfGuard },
    { provide: APP_GUARD, useClass: AppCheckGuard },
    { provide: APP_INTERCEPTOR, useClass: RequestTracingInterceptor },
    { provide: APP_INTERCEPTOR, useClass: IdempotencyInterceptor },
  ],
})
export class AppModule {}
