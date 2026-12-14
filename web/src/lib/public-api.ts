export interface PublicExamPatternDto {
  id: string;
  stageName: string;
  examMode: string | null;
  numberOfQuestions: number | null;
  maxMarks: number | null;
  durationMinutes: number | null;
  negativeMarking: string | null;
  languageOptions: string[];
}

export interface PublicExamSyllabusDto {
  id: string;
  stageName: string;
  subjectName: string;
  topics: string[];
  weightageMarks: number | null;
  syllabusPdfUrl: string | null;
}

export interface PublicRecruitmentDto {
  id: string;
  referenceNumber: string;
  title: string;
  shortName?: string | null;
  conductingDepartment?: string | null;
  recruitmentLevel?: string | null;
  advertisementNumber?: string | null;
  recruitmentYear?: number | null;
  authorityId: string;
  authorityName: string;
  authorityCode: string;
  category: string;
  stateCodes: string[];
  vacancyCount: number | null;
  qualificationSummary: string | null;
  ageLimitSummary: string | null;
  categoryRelaxationsSummary: string | null;
  applicationFeeSummary: string | null;
  salarySummary: string | null;
  applicationMethod?: string | null;
  nationalityReq?: string | null;
  genderRestriction?: string | null;
  physicalStandards?: string | null;
  technicalQualification?: string | null;
  reservationDetails?: string | null;
  requiredDocuments?: string[];
  selectionProcedure: string[];
  examPatterns?: PublicExamPatternDto[];
  examSyllabi?: PublicExamSyllabusDto[];
  openingDateIso: string | null;
  closingDateIso: string | null;
  examDateIso: string | null;
  admitCardDateIso?: string | null;
  resultDateIso?: string | null;
  officialNotificationUrl: string | null;
  officialApplicationUrl: string | null;
  verificationStatus: string;
  lifecycleBadge?: string;
  isPostponed?: boolean;
  isCancelled?: boolean;
  lastVerifiedAtIso: string | null;
  revisionNumber: number;
  revisionNotes: string | null;
  isMachineTranslated: boolean;
}

export interface PagedResponse<T> {
  items: T[];
  page: number;
  pageSize: number;
  totalCount: number;
}

export interface PublicAuthorityDto {
  id: string;
  code: string;
  name: string;
  category: string;
  stateCode: string;
  officialWebsiteUrl: string;
}

export interface PublicStateDto {
  code: string;
  name: string;
  isUnionTerritory: boolean;
}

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
}

export interface PublicResultOrKeyDto {
  id: string;
  recruitmentId: string;
  recruitmentTitle: string;
  authorityCode: string;
  authorityName: string;
  title: string;
  officialUrl: string;
  publishedAtIso: string;
  verificationStatus: string;
}

export interface PublicCutoffDto {
  id: string;
  recruitmentId: string;
  recruitmentTitle: string;
  authorityCode: string;
  categoryCode: string;
  cutoffScore: number;
  maxScore: number | null;
  stageName: string;
}

export interface PublicAdmitCardDto {
  id: string;
  title: string;
  summary: string;
  authorityName: string;
  stateCode: string;
  officialUrl: string;
  publishedAtIso: string;
  retrievedAtIso: string;
  verificationStatus: string;
  revisionNumber: number;
}

export interface PublicExamCalendarEventDto {
  id: string;
  recruitmentId: string;
  recruitmentTitle: string;
  authorityCode: string;
  authorityName: string;
  eventType: string;
  title: string;
  startsAtIso: string;
  endsAtIso: string | null;
  isCancelled: boolean;
  revisionNumber: number;
  officialUrl: string | null;
}

export interface LiveRadarItemDto {
  id: string;
  title: string;
  authorityCode: string;
  authorityName: string;
  stateCodes: string[];
  statusBadge: 'DISCOVERED' | 'VERIFIED' | 'PUBLISHED';
  isOfficiallyVerified: boolean;
  category: string;
  officialUrl: string | null;
  vacancyCount: number | null;
  closingDateIso: string | null;
  timestampIso: string;
  note: string | null;
}

export interface LiveRadarFeedDto {
  generatedAtIso: string;
  stateFilter: string | null;
  latestDiscoveredNotices: LiveRadarItemDto[];
  latestVerifiedRecruitments: LiveRadarItemDto[];
  latestPublishedVacancies: LiveRadarItemDto[];
  closingSoonApplications: LiveRadarItemDto[];
  latestResults: LiveRadarItemDto[];
  latestAdmitCards: LiveRadarItemDto[];
  recentAnswerKeys: LiveRadarItemDto[];
  examPostponements: LiveRadarItemDto[];
  importantCorrections: LiveRadarItemDto[];
  stateActivity: Array<{
    stateCode: string;
    verifiedRecruitments: number;
    discoveredNotices: number;
  }>;
}

const API_BASE =
  process.env.NEXT_PUBLIC_API_BASE_URL?.replace(/\/$/, '') ?? 'http://localhost:4000/api/v1';

async function safeGet<T>(path: string): Promise<{ data: T | null; error: string | null }> {
  try {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 5000);
    const res = await fetch(`${API_BASE}${path}`, {
      next: { revalidate: 60 },
      signal: controller.signal,
    });
    clearTimeout(timer);
    if (!res.ok) {
      return { data: null, error: `API returned HTTP ${res.status}` };
    }
    const json = (await res.json()) as T;
    return { data: json, error: null };
  } catch (err) {
    return {
      data: null,
      error: err instanceof Error ? err.message : 'Unable to connect to StudentHelper API',
    };
  }
}

export const publicApi = {
  listRecruitments: (params: {
    q?: string;
    state?: string;
    authority?: string;
    category?: string;
    examType?: string;
    view?: string;
    qualification?: string;
    age?: string;
    closingBefore?: string;
    page?: number;
  }) => {
    const qs = new URLSearchParams();
    if (params.q) qs.set('q', params.q);
    if (params.state) qs.set('state', params.state);
    if (params.authority) qs.set('authority', params.authority);
    if (params.category) qs.set('category', params.category);
    if (params.examType) qs.set('examType', params.examType);
    if (params.view && params.view !== 'ALL') qs.set('view', params.view);
    if (params.qualification) qs.set('qualification', params.qualification);
    if (params.age) qs.set('age', params.age);
    if (params.closingBefore) qs.set('closingBefore', params.closingBefore);
    if (params.page) qs.set('page', String(params.page));
    const query = qs.toString();
    return safeGet<PagedResponse<PublicRecruitmentDto>>(
      `/recruitments${query ? `?${query}` : ''}`,
    );
  },
  getRecruitmentById: (id: string) =>
    safeGet<PublicRecruitmentDto>(`/recruitments/${encodeURIComponent(id)}`),
  listAuthorities: () => safeGet<PublicAuthorityDto[]>('/authorities'),
  listStates: () => safeGet<PublicStateDto[]>('/states'),
  listNews: (params: { type?: string; state?: string; q?: string; page?: number }) => {
    const qs = new URLSearchParams();
    if (params.type) qs.set('type', params.type);
    if (params.state) qs.set('state', params.state);
    if (params.q) qs.set('q', params.q);
    if (params.page) qs.set('page', String(params.page));
    const query = qs.toString();
    return safeGet<PagedResponse<PublicNewsNoticeDto>>(`/news${query ? `?${query}` : ''}`);
  },
  listAdmitCards: (state?: string) =>
    safeGet<PagedResponse<PublicAdmitCardDto>>(
      `/admit-cards${state ? `?state=${encodeURIComponent(state)}` : ''}`,
    ),
  listResults: () => safeGet<PagedResponse<PublicResultOrKeyDto>>('/results'),
  listAnswerKeys: () => safeGet<PagedResponse<PublicResultOrKeyDto>>('/results/answer-keys'),
  listCutoffs: () => safeGet<PublicCutoffDto[]>('/results/cutoffs'),
  listCalendarEvents: () =>
    safeGet<{ items: PublicExamCalendarEventDto[]; totalCount: number }>('/calendar/events'),
  getLiveRadar: (state?: string) =>
    safeGet<LiveRadarFeedDto>(
      `/radar/live${state ? `?state=${encodeURIComponent(state)}` : ''}`,
    ),
};
