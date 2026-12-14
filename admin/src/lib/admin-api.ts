import type { AdminSessionUser } from './rbac';

const API_BASE =
  process.env.NEXT_PUBLIC_API_BASE_URL?.replace(/\/$/, '') ?? 'http://localhost:4000/api/v1';

const TOKEN_STORAGE_KEY = 'examsaathi_admin_id_token';

export function getStoredAdminToken(): string {
  if (typeof window === 'undefined') return '';
  return window.sessionStorage.getItem(TOKEN_STORAGE_KEY) ?? '';
}

export function setStoredAdminToken(token: string): void {
  if (typeof window === 'undefined') return;
  if (token.trim()) {
    window.sessionStorage.setItem(TOKEN_STORAGE_KEY, token.trim());
  } else {
    window.sessionStorage.removeItem(TOKEN_STORAGE_KEY);
  }
}

async function apiRequest<T>(path: string, init?: RequestInit): Promise<T> {
  const token = getStoredAdminToken();
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
  };

  const res = await fetch(`${API_BASE}${path}`, {
    ...init,
    headers: { ...headers, ...(init?.headers as Record<string, string> | undefined) },
    cache: 'no-store',
  });

  if (!res.ok) {
    let message = `HTTP ${res.status}`;
    try {
      const payload = (await res.json()) as { error?: { message?: string | string[] } | string };
      if (typeof payload.error === 'string') {
        message = payload.error;
      } else if (payload.error?.message) {
        message = Array.isArray(payload.error.message)
          ? payload.error.message.join(', ')
          : payload.error.message;
      }
    } catch {
      // keep HTTP status message
    }
    throw new Error(message);
  }

  return (await res.json()) as T;
}

export interface AdminOverviewDto {
  recruitmentsByState: Record<string, number>;
  newlyDiscoveredNoticesCount: number;
  pendingReviewCount: number;
  publishedCount: number;
  authorityCount: number;
  totalRegisteredSources: number;
  activeSourceCount: number;
  failedSourcesCount: number;
  collectionSuccessRate: number | null;
  newsCount: number;
  publishedNewsCount: number;
  resultsCount: number;
  admitCardsCount: number;
  failedExtractionJobsCount: number;
  notificationFailuresCount: number;
  unresolvedAlertsCount: number;
  openTickets: number;
  recentAuditLogs: AdminAuditLogDto[];
}

export interface AdminRecruitmentDto {
  id: string;
  referenceNumber: string;
  title: string;
  verificationState: string;
  revisionNumber: number;
  updatedAt: string;
  authority: { code: string; name: string };
  category: { slug: string; name: string };
  states?: Array<{ stateCode: string }>;
  officialLinks?: Array<{ linkType: string; url: string }>;
}

export interface AdminAuthorityDto {
  id: string;
  code: string;
  name: string;
  category: string;
  stateCode: string;
  officialWebsiteUrl: string;
}

export type CollectorTypeValue =
  | 'OFFICIAL_API'
  | 'RSS'
  | 'AUTHORIZED_WEBSITE_MONITOR'
  | 'MANUAL_UPLOAD'
  | 'AUTHORIZED_DOCUMENT_FEED';

export type SourceHealthStatusValue =
  | 'HEALTHY'
  | 'DEGRADED'
  | 'FAILING'
  | 'BLOCKED'
  | 'DISABLED'
  | 'UNKNOWN';

export interface AdminSourceDto {
  id: string;
  sourceName: string;
  stateCode: string;
  sourceCategory: string;
  sourceType: string;
  adapterType: string;
  collectorType: CollectorTypeValue;
  endpointUrl: string;
  collectionIntervalMinutes: number;
  accessPolicy: string;
  isActive: boolean;
  lastRunAt: string | null;
  lastCheckedAt: string | null;
  lastSuccessfulAt: string | null;
  lastDetectedUpdateAt: string | null;
  lastStatus: string | null;
  errorStatus: string | null;
  consecutiveFailures: number;
  healthStatus: SourceHealthStatusValue;
  authority: { code: string; name: string; stateCode?: string };
}

export interface SourceAdapterDto {
  id: string;
  adapterKey: string;
  displayName: string;
  collectorType: CollectorTypeValue;
  supportedCategories: string[];
  defaultIntervalMins: number;
  isEnabled: boolean;
  description: string | null;
}

export interface SourceRunDto {
  id: string;
  sourceId: string;
  status: string;
  startedAt: string;
  finishedAt: string | null;
  durationMs: number | null;
  httpStatusCode: number | null;
  itemsFetched: number;
  newItemsCount: number;
  duplicateCount: number;
  documentsFound: number;
  errorMessage: string | null;
  source?: {
    id: string;
    sourceName: string;
    adapterType: string;
    authority: { code: string; name: string };
  };
}

export interface SourceHealthSummaryDto {
  totalSources: number;
  activeSources: number;
  disabledSources: number;
  healthySources: number;
  degradedSources: number;
  failingSources: number;
  collectionSuccessRate: number | null;
  recentRuns: SourceRunDto[];
  unresolvedAlerts: Array<{
    id: string;
    severity: string;
    category: string;
    message: string;
    createdAt: string;
  }>;
}

export interface AdminAuditLogDto {
  id: string;
  action: string;
  entityType: string;
  entityId: string;
  createdAt: string;
  admin: { displayName: string; email: string };
}

export interface AdminNewsDto {
  id: string;
  title: string;
  summary: string;
  sourceUrl: string;
  stateCode: string;
  verificationState: string;
  publishedAt: string;
  category: { slug: string; name: string };
}

export const adminApi = {
  getMe: () => apiRequest<AdminSessionUser>('/admin/me'),
  getOverview: () => apiRequest<AdminOverviewDto>('/admin/overview'),
  listRecruitments: (state?: string, q?: string) => {
    const params = new URLSearchParams();
    if (state) params.set('state', state);
    if (q) params.set('q', q);
    const qs = params.toString();
    return apiRequest<AdminRecruitmentDto[]>(`/admin/recruitments${qs ? `?${qs}` : ''}`);
  },
  createRecruitmentDraft: (body: {
    authorityCode: string;
    categorySlug: string;
    referenceNumber: string;
    title: string;
    stateCodes: string[];
    vacancyCount?: number;
    closingDateIso?: string;
    officialNotificationUrl?: string;
    officialApplicationUrl?: string;
  }) =>
    apiRequest<AdminRecruitmentDto>('/admin/recruitments', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  getVerificationQueue: () => apiRequest<AdminRecruitmentDto[]>('/admin/verification-queue'),
  listVerificationCenterQueue: (status?: string) => {
    const qs = status ? `?status=${encodeURIComponent(status)}` : '';
    return apiRequest<
      Array<{
        id: string;
        entityType: string;
        entityId: string;
        extractedRecordId: string | null;
        priority: number;
        status: string;
        reviewerAdminId: string | null;
        reviewNotes: string | null;
        verifiedAt: string | null;
        createdAt: string;
        extractedRecord?: {
          id: string;
          title: string;
          authorityCode: string;
          referenceNumber: string | null;
          sourceUrl: string;
          overallConfidence: number;
          verificationState: string;
          missingFields: string[];
          document?: {
            id: string;
            fileName: string;
            originalUrl: string;
            pageCount: number | null;
          } | null;
          _count?: { evidence: number };
        } | null;
      }>
    >(`/verification/queue${qs}`);
  },
  getVerificationDossier: (queueItemId: string) =>
    apiRequest<{
      queueItem: {
        id: string;
        entityType: string;
        entityId: string;
        priority: number;
        status: string;
        reviewerAdminId: string | null;
        reviewNotes: string | null;
        verifiedAt: string | null;
      };
      officialVerificationBadge: string;
      extractedRecord: {
        id: string;
        title: string;
        authorityCode: string;
        referenceNumber: string | null;
        sourceUrl: string;
        overallConfidence: number;
        verificationState: string;
        missingFields: string[];
        structuredPayload: Record<string, unknown>;
      } | null;
      sourceDocument: {
        id: string;
        fileName: string;
        originalUrl: string;
        mimeType: string;
        pageCount: number | null;
        usedOcr: boolean;
        detectedLanguage: string | null;
        safetyScanPassed: boolean;
        hasLocalImmutableFile: boolean;
        extractedTextPreview: string;
      } | null;
      evidence: Array<{
        id: string;
        fieldName: string;
        originalValue: string | null;
        correctedValue: string | null;
        pageNumber: number | null;
        supportingText: string | null;
        extractionMethod: string;
        confidenceScore: number;
        verificationState: string;
      }>;
      revisions: Array<{
        id: string;
        revision: number;
        diffJson: Record<string, unknown>;
        createdBy: string;
        createdAt: string;
      }>;
      changeEvents: Array<{
        id: string;
        changeType: string;
        summary: string;
        detectedAt: string;
      }>;
    }>(`/verification/queue/${queueItemId}/dossier`),
  correctEvidenceField: (evidenceId: string, body: { correctedValue: string; note?: string }) =>
    apiRequest<{ id: string; correctedValue: string | null; verificationState: string }>(
      `/verification/evidence/${evidenceId}`,
      { method: 'PATCH', body: JSON.stringify(body) },
    ),
  submitVerificationDecision: (
    queueItemId: string,
    body: { decision: 'APPROVE' | 'REJECT' | 'REQUEST_CORRECTION' | 'WITHDRAW'; reviewNotes?: string },
  ) =>
    apiRequest<{ id: string; status: string; officialVerificationBadge: string }>(
      `/verification/queue/${queueItemId}/decision`,
      { method: 'POST', body: JSON.stringify(body) },
    ),
  publishVerifiedExtractedRecord: (
    extractedRecordId: string,
    body: { categorySlug?: string; revisionSummary?: string; comment?: string } = {},
  ) =>
    apiRequest<{
      published: boolean;
      recruitmentId: string;
      referenceNumber: string;
      revisionNumber: number;
      verificationState: string;
    }>(`/verification/extracted/${extractedRecordId}/publish`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  publishDiscoveredToNews: (
    rawArticleId: string,
    body: { categorySlug?: string; stateCode?: string } = {},
  ) =>
    apiRequest<{
      published: boolean;
      newsArticleId: string;
      title: string;
      verificationState: string;
    }>(`/verification/discovered/${rawArticleId}/publish-news`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  listDiscoveredNotices: (limit = 100) =>
    apiRequest<
      Array<{
        id: string;
        headline: string;
        shortSummary: string | null;
        publisher: string;
        originalUrl: string;
        stateCode: string;
        categorySlug: string;
        publishedAt: string | null;
        retrievedAt: string;
        verificationState: string;
        source: {
          id: string;
          sourceName: string;
          stateCode: string;
          authority: { code: string; name: string };
        };
      }>
    >(`/verification/discovered?limit=${limit}`),
  transitionRecruitment: (
    id: string,
    body: { targetState: string; comment?: string; revisionSummary?: string },
  ) =>
    apiRequest<AdminRecruitmentDto>(`/verification/recruitments/${id}/transition`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  listAuthorities: () => apiRequest<AdminAuthorityDto[]>('/authorities'),
  registerAuthority: (body: {
    code: string;
    name: string;
    category: string;
    stateCode: string;
    officialWebsiteUrl: string;
  }) =>
    apiRequest<AdminAuthorityDto>('/authorities', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  listStates: () =>
    apiRequest<Array<{ code: string; name: string; isUnionTerritory: boolean }>>('/states'),
  listSources: (filters?: {
    state?: string;
    category?: string;
    collectorType?: string;
    healthStatus?: string;
    enabled?: boolean;
  }) => {
    const params = new URLSearchParams();
    if (filters?.state) params.set('state', filters.state);
    if (filters?.category) params.set('category', filters.category);
    if (filters?.collectorType) params.set('collectorType', filters.collectorType);
    if (filters?.healthStatus) params.set('healthStatus', filters.healthStatus);
    if (filters?.enabled !== undefined) params.set('enabled', String(filters.enabled));
    const qs = params.toString();
    return apiRequest<AdminSourceDto[]>(`/sources${qs ? `?${qs}` : ''}`);
  },
  getSourceHealth: () => apiRequest<SourceHealthSummaryDto>('/sources/health'),
  listSourceAdapters: () => apiRequest<SourceAdapterDto[]>('/sources/adapters'),
  listSourceRuns: (sourceId: string) => apiRequest<SourceRunDto[]>(`/sources/${sourceId}/runs`),
  registerSource: (body: {
    authorityCode: string;
    sourceName?: string;
    stateCode?: string;
    sourceCategory?: string;
    sourceType?: string;
    adapterType: string;
    collectorType?: CollectorTypeValue;
    endpointUrl: string;
    collectionIntervalMinutes?: number;
    accessPolicy?: string;
    isActive?: boolean;
  }) =>
    apiRequest<AdminSourceDto>('/sources', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateSource: (
    id: string,
    body: {
      sourceName?: string;
      endpointUrl?: string;
      collectionIntervalMinutes?: number;
      collectorType?: CollectorTypeValue;
      accessPolicy?: string;
      isActive?: boolean;
    },
  ) =>
    apiRequest<AdminSourceDto>(`/sources/${id}`, {
      method: 'PATCH',
      body: JSON.stringify(body),
    }),
  deleteSource: (id: string) =>
    apiRequest<{ deleted: boolean; id: string }>(`/sources/${id}`, {
      method: 'DELETE',
    }),
  triggerSourceIngest: (sourceId: string) =>
    apiRequest<{
      sourceId: string;
      runId: string;
      status: string;
      notModified: boolean;
      itemsFetched: number;
      newItemsCount: number;
      duplicateCount: number;
      documentsDiscovered: number;
      errorMessage?: string;
    }>(`/collectors/sources/${sourceId}/run`, {
      method: 'POST',
    }),
  runDueCollectors: () =>
    apiRequest<{ evaluated: number; executed: number }>('/collectors/run-due', {
      method: 'POST',
    }),
  listSourceDocuments: (status?: string) => {
    const qs = status ? `?status=${encodeURIComponent(status)}` : '';
    return apiRequest<
      Array<{
        id: string;
        fileName: string;
        originalUrl: string;
        mimeType: string;
        fileSizeBytes: number;
        pageCount: number | null;
        detectedLanguage: string | null;
        extractionStatus: string;
        usedOcr: boolean;
        safetyScanPassed: boolean;
        errorMessage: string | null;
        downloadedAt: string;
        source?: { sourceName: string; authority: { code: string; name: string } };
      }>
    >(`/documents-ingestion${qs}`);
  },
  processSourceDocument: (id: string) =>
    apiRequest<{ id: string; extractionStatus: string; pageCount: number | null }>(
      `/documents-ingestion/${id}/process`,
      { method: 'POST' },
    ),
  getAiExtractionProviders: () =>
    apiRequest<{
      aiProvider: string;
      ocrProvider: string;
      directAutoPublishAllowed: boolean;
    }>('/ai-extraction/providers'),
  listExtractedRecords: (status?: string) => {
    const qs = status ? `?status=${encodeURIComponent(status)}` : '';
    return apiRequest<
      Array<{
        id: string;
        sourceId: string;
        documentId: string | null;
        recordType: string;
        authorityCode: string;
        referenceNumber: string | null;
        title: string;
        sourceUrl: string;
        stateCodes: string[];
        structuredPayload: Record<string, unknown>;
        missingFields: string[];
        aiProvider: string;
        extractionStatus: string;
        overallConfidence: number;
        verificationState: string;
        createdAt: string;
        document?: {
          id: string;
          fileName: string;
          pageCount: number | null;
          usedOcr: boolean;
          detectedLanguage: string | null;
          originalUrl: string;
        } | null;
        _count?: { evidence: number };
      }>
    >(`/ai-extraction/records${qs}`);
  },
  getExtractedRecord: (id: string) =>
    apiRequest<{
      id: string;
      title: string;
      authorityCode: string;
      referenceNumber: string | null;
      sourceUrl: string;
      aiProvider: string;
      overallConfidence: number;
      verificationState: string;
      missingFields: string[];
      structuredPayload: Record<string, unknown>;
      evidence: Array<{
        id: string;
        fieldName: string;
        originalValue: string | null;
        correctedValue: string | null;
        pageNumber: number | null;
        supportingText: string | null;
        extractionMethod: string;
        confidenceScore: number;
        verificationState: string;
      }>;
    }>(`/ai-extraction/records/${id}`),
  triggerDocumentOcr: (documentId: string, force = false) =>
    apiRequest<{ skipped: boolean; reason?: string; provider?: string }>(
      `/ai-extraction/documents/${documentId}/ocr`,
      { method: 'POST', body: JSON.stringify({ force }) },
    ),
  triggerAiExtraction: (documentId: string, forceDeterministic = false) =>
    apiRequest<{ id: string; title: string; verificationState: string; overallConfidence: number }>(
      `/ai-extraction/documents/${documentId}/extract`,
      { method: 'POST', body: JSON.stringify({ forceDeterministic }) },
    ),
  listChangeEvents: (params?: { changeType?: string; requiresReview?: boolean }) => {
    const sp = new URLSearchParams();
    if (params?.changeType) sp.set('changeType', params.changeType);
    if (params?.requiresReview !== undefined) sp.set('requiresReview', String(params.requiresReview));
    const qs = sp.toString();
    return apiRequest<
      Array<{
        id: string;
        sourceId: string;
        entityType: string;
        entityId: string | null;
        changeType: string;
        summary: string;
        officialUrl: string;
        requiresReview: boolean;
        detectedAt: string;
        source?: { sourceName: string; authority: { code: string; name: string } };
      }>
    >(`/deduplication/change-events${qs ? `?${qs}` : ''}`);
  },
  evaluateDeduplication: (extractedRecordId: string) =>
    apiRequest<{
      classification: string;
      matchedBy: string | null;
      revisionNumber: number | null;
      changeEvents: Array<{ id: string; changeType: string; summary: string }>;
    }>(`/deduplication/evaluate/${extractedRecordId}`, { method: 'POST' }),
  acknowledgeChangeEvent: (eventId: string) =>
    apiRequest<{ id: string; requiresReview: boolean }>(
      `/deduplication/change-events/${eventId}/acknowledge`,
      { method: 'POST' },
    ),
  listNews: () => apiRequest<AdminNewsDto[]>('/admin/news'),
  listAdminResults: () =>
    apiRequest<{
      items: Array<{
        id: string;
        recruitmentId: string;
        recruitmentTitle: string;
        authorityCode: string;
        title: string;
        officialUrl: string;
        publishedAtIso: string;
        verificationStatus: string;
      }>;
    }>('/results/admin'),
  createResultDraft: (body: { recruitmentId: string; title: string; officialUrl: string }) =>
    apiRequest<{ id: string }>('/results/admin', { method: 'POST', body: JSON.stringify(body) }),
  verifyResult: (id: string, targetState: string) =>
    apiRequest<{ id: string }>(`/results/admin/${id}/verify`, {
      method: 'PATCH',
      body: JSON.stringify({ targetState }),
    }),
  listAdminAnswerKeys: () =>
    apiRequest<{
      items: Array<{
        id: string;
        recruitmentId: string;
        recruitmentTitle: string;
        authorityCode: string;
        title: string;
        officialUrl: string;
        publishedAtIso: string;
        verificationStatus: string;
      }>;
    }>('/results/admin/answer-keys'),
  createAnswerKeyDraft: (body: { recruitmentId: string; title: string; officialUrl: string }) =>
    apiRequest<{ id: string }>('/results/admin/answer-keys', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  verifyAnswerKey: (id: string, targetState: string) =>
    apiRequest<{ id: string }>(`/results/admin/answer-keys/${id}/verify`, {
      method: 'PATCH',
      body: JSON.stringify({ targetState }),
    }),
  listCutoffs: () =>
    apiRequest<
      Array<{
        id: string;
        recruitmentId: string;
        recruitmentTitle: string;
        authorityCode: string;
        categoryCode: string;
        cutoffScore: number;
        maxScore: number | null;
        stageName: string;
      }>
    >('/results/cutoffs'),
  createCutoff: (body: {
    recruitmentId: string;
    categoryCode: string;
    cutoffScore: number;
    maxScore?: number;
    stageName: string;
  }) =>
    apiRequest<{ id: string }>('/results/admin/cutoffs', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  listAdminAdmitCards: () =>
    apiRequest<{
      items: Array<{
        id: string;
        title: string;
        summary: string;
        authorityName: string;
        stateCode: string;
        officialUrl: string;
        publishedAtIso: string;
        verificationStatus: string;
      }>;
    }>('/admit-cards/admin'),
  createAdmitCardDraft: (body: {
    title: string;
    summary: string;
    authorityName: string;
    officialUrl: string;
    stateCode?: string;
  }) =>
    apiRequest<{ id: string }>('/admit-cards/admin', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  verifyAdmitCard: (id: string, targetState: string) =>
    apiRequest<{ id: string }>(`/admit-cards/admin/${id}/verify`, {
      method: 'PATCH',
      body: JSON.stringify({ targetState }),
    }),
  listCalendarEvents: () =>
    apiRequest<{
      items: Array<{
        id: string;
        recruitmentId: string;
        recruitmentTitle: string;
        authorityCode: string;
        eventType: string;
        title: string;
        startsAtIso: string;
        endsAtIso: string | null;
        isCancelled: boolean;
      }>;
    }>('/calendar/events?includeCancelled=true'),
  createCalendarEvent: (body: {
    recruitmentId: string;
    eventType: string;
    title: string;
    startsAtIso: string;
  }) =>
    apiRequest<{ id: string }>('/calendar/admin/events', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateCalendarEvent: (
    id: string,
    body: { eventType?: string; startsAtIso?: string; isCancelled?: boolean },
  ) =>
    apiRequest<{ id: string }>(`/calendar/admin/events/${id}`, {
      method: 'PATCH',
      body: JSON.stringify(body),
    }),
  createNewsDraft: (body: {
    categorySlug: string;
    sourceName: string;
    sourceUrl: string;
    title: string;
    summary: string;
    stateCode: string;
    publishedAtIso: string;
  }) =>
    apiRequest<AdminNewsDto>('/admin/news', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  listAuditLogs: (limit = 50) => apiRequest<AdminAuditLogDto[]>(`/admin/audit-logs?limit=${limit}`),
  listUsers: () =>
    apiRequest<Array<{ id: string; email: string | null; isActive: boolean; createdAt: string }>>(
      '/admin/users',
    ),
  listSupportTickets: () =>
    apiRequest<Array<{ id: string; email: string; subject: string; status: string; createdAt: string }>>(
      '/admin/support-tickets',
    ),
  listAdSettings: () =>
    apiRequest<Array<{ placementKey: string; platform: string; enabled: boolean; testMode: boolean; frequencyCapHr: number }>>(
      '/admin/ad-settings',
    ),
  listFeatureFlags: () =>
    apiRequest<Array<{ key: string; enabled: boolean; description: string | null }>>(
      '/admin/feature-flags',
    ),
  getSearchIndexStatus: () =>
    apiRequest<{
      configured: boolean;
      status: string;
      dbVerifiedRecruitments: number;
      dbVerifiedNews: number;
      collections: Array<{ name: string; numDocuments: number }>;
      feedCacheVersions: Record<string, number>;
    }>('/search/admin/status'),
  triggerSearchReindex: () =>
    apiRequest<{
      configured: boolean;
      indexedRecruitments: number;
      indexedNews: number;
    }>('/search/admin/reindex', { method: 'POST' }),
  getFirestoreSyncStatus: () =>
    apiRequest<{ configured: boolean; status: string }>('/firestore-sync/status'),
  pushAllToFirestore: () =>
    apiRequest<{
      synced: boolean;
      reason?: string;
      recruitments: number;
      notices: number;
      calendarEvents: number;
      authorities: number;
    }>('/firestore-sync/push-all', { method: 'POST' }),
  listNotificationDispatches: (limit = 50) =>
    apiRequest<
      Array<{
        id: string;
        dedupeKey: string;
        entityType: string;
        entityId: string;
        eventType: string;
        targetUserCount: number;
        successCount: number;
        failureCount: number;
        status: string;
        errorMessage: string | null;
        dispatchedAt: string;
      }>
    >(`/notifications/admin/dispatches?limit=${limit}`),
  triggerVerifiedBroadcast: (body: {
    entityType: 'RECRUITMENT' | 'NEWS_ARTICLE' | 'RESULT' | 'ADMIT_CARD' | 'ANSWER_KEY';
    entityId: string;
    eventType:
      | 'NEW_RECRUITMENT'
      | 'DEADLINE_EXTENSION'
      | 'EXAM_POSTPONEMENT'
      | 'RECRUITMENT_CANCELLATION'
      | 'NEW_RESULT'
      | 'NEW_ANSWER_KEY'
      | 'NEW_ADMIT_CARD'
      | 'NEW_NEWS';
    title: string;
    body: string;
    authorityCode?: string;
    stateCodes?: string[];
  }) =>
    apiRequest<{ skipped: boolean; reason?: string; dispatch?: { status: string } }>(
      '/notifications/admin/broadcast',
      { method: 'POST', body: JSON.stringify(body) },
    ),
  getExamDiscoveryMetrics: () =>
    apiRequest<{
      totalDiscoveredExaminations: number;
      newlyDiscoveredExaminations: number;
      pendingVerification: number;
      verifiedExaminations: number;
      publishedExaminations: number;
      updatedExaminations: number;
      duplicateRecords: number;
      failedSourceChecks: number;
      authoritiesMonitored: number;
      lastDiscoveryTime: string | null;
      nextScheduledDiscovery: string | null;
      extractionFailures: number;
      pendingProposedAuthorities: number;
    }>('/exam-discovery/metrics'),
  listDiscoveryExams: (status?: string) => {
    const qs = status ? `?status=${encodeURIComponent(status)}` : '';
    return apiRequest<
      Array<{
        id: string;
        entityType: string;
        entityId: string;
        extractedRecordId: string | null;
        priority: number;
        status: string;
        reviewNotes: string | null;
        createdAt: string;
        extractedRecord?: {
          id: string;
          title: string;
          authorityCode: string;
          referenceNumber: string | null;
          sourceUrl: string;
          overallConfidence: number;
          verificationState: string;
          linkedEntityId: string | null;
          missingFields: string[];
          document?: {
            id: string;
            fileName: string;
            originalUrl: string;
            pageCount: number | null;
          } | null;
          _count?: { evidence: number };
        } | null;
      }>
    >(`/exam-discovery/exams${qs}`);
  },
  getDiscoveryExamReview: (queueItemId: string) =>
    apiRequest<{
      queueItem: {
        id: string;
        entityType: string;
        entityId: string;
        status: string;
        reviewNotes: string | null;
      };
      officialVerificationBadge: string;
      strictBulkApproval: { eligible: boolean; reasons: string[] };
      extractedRecord: {
        id: string;
        title: string;
        authorityCode: string;
        referenceNumber: string | null;
        sourceUrl: string;
        overallConfidence: number;
        verificationState: string;
        linkedEntityId: string | null;
        missingFields: string[];
        structuredPayload: Record<string, unknown>;
      } | null;
      sourceDocument: {
        id: string;
        fileName: string;
        originalUrl: string;
        pageCount: number | null;
        usedOcr: boolean;
        safetyScanPassed: boolean;
        extractedTextPreview: string;
      } | null;
      evidence: Array<{
        id: string;
        fieldName: string;
        originalValue: string | null;
        correctedValue: string | null;
        pageNumber: number | null;
        supportingText: string | null;
        extractionMethod: string;
        confidenceScore: number;
        verificationState: string;
      }>;
      revisions: Array<{
        id: string;
        revision: number;
        diffJson: Record<string, unknown>;
        createdBy: string;
        createdAt: string;
      }>;
      changeEvents: Array<{
        id: string;
        changeType: string;
        summary: string;
        detectedAt: string;
      }>;
    }>(`/exam-discovery/exams/${queueItemId}/review`),
  runNationwideDiscovery: (body: { stateCode?: string; sourceIds?: string[] } = {}) =>
    apiRequest<{ evaluated: number; executed: number }>('/exam-discovery/run', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  bulkApproveStrict: (body: { queueItemIds: string[]; reviewNotes?: string }) =>
    apiRequest<{
      approvedCount: number;
      approvedIds: string[];
      skippedCount: number;
      skipped: Array<{ queueItemId: string; reasons: string[] }>;
    }>('/exam-discovery/bulk-approve', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  unpublishRecruitment: (recruitmentId: string, body: { reason?: string; targetState?: string } = {}) =>
    apiRequest<{ id: string; verificationState: string }>(
      `/exam-discovery/recruitments/${recruitmentId}/unpublish`,
      { method: 'POST', body: JSON.stringify(body) },
    ),
  listProposedAuthorities: (status?: string) => {
    const qs = status ? `?status=${encodeURIComponent(status)}` : '';
    return apiRequest<
      Array<{
        id: string;
        proposedCode: string;
        proposedName: string;
        domain: string;
        officialWebsiteUrl: string;
        stateCode: string;
        category: string;
        sampleNoticeTitle: string | null;
        status: string;
        createdAt: string;
      }>
    >(`/exam-discovery/proposed-authorities${qs}`);
  },
  reviewProposedAuthority: (
    proposalId: string,
    body: { decision: 'APPROVE' | 'REJECT'; adapterType?: string; reviewNotes?: string; createSource?: boolean },
  ) =>
    apiRequest<{ proposal: { id: string; status: string } }>(
      `/exam-discovery/proposed-authorities/${proposalId}/decision`,
      { method: 'POST', body: JSON.stringify(body) },
    ),
};
