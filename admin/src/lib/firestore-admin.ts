import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  query,
  serverTimestamp,
  setDoc,
  where,
  writeBatch,
} from 'firebase/firestore';
import { getFirebaseDb } from './firebase-client';

export const AUTHORITY_CATEGORIES = [
  'RRB',
  'SSC',
  'UPSC',
  'BANKING',
  'DEFENCE',
  'STATE_PSC',
  'STATE_BOARD',
  'POLICE',
  'TEACHING',
  'PSU',
  'APPRENTICESHIP',
  'OTHER',
] as const;

export const NOTICE_MODULE_TYPES = [
  'VACANCY_NEWS',
  'ANNOUNCEMENT',
  'EXAM_SCHEDULE',
  'ADMIT_CARD',
  'ANSWER_KEY',
  'RESULT',
  'CUTOFF',
  'MERIT_LIST',
  'DOCUMENT_VERIFICATION',
  'CANCELLATION',
  'GOVT_SCHEME',
  'CURRENT_AFFAIRS',
] as const;

export const CALENDAR_EVENT_TYPES = [
  'EXAM_DATE',
  'APPLICATION_DEADLINE',
  'ADMIT_CARD_RELEASE',
  'RESULT_DECLARATION',
  'EXAM_POSTPONEMENT',
  'DOCUMENT_VERIFICATION',
  'COUNSELLING',
] as const;

export interface FirestoreRecruitment {
  id: string;
  referenceNumber: string;
  title: string;
  authorityId: string;
  authorityCode: string;
  authorityName: string;
  category: string;
  stateCodes: string[];
  vacancyCount: number | null;
  qualificationSummary: string | null;
  ageLimitSummary: string | null;
  categoryRelaxationsSummary: string | null;
  applicationFeeSummary: string | null;
  salarySummary: string | null;
  selectionProcedure: string[];
  openingDateIso: string | null;
  closingDateIso: string | null;
  examDateIso: string | null;
  officialNotificationUrl: string | null;
  officialApplicationUrl: string | null;
  verificationStatus: 'VERIFIED' | 'PUBLISHED' | 'ARCHIVED' | 'WITHDRAWN';
  lastVerifiedAtIso: string | null;
  revisionNumber: number;
  revisionNotes: string | null;
  isMachineTranslated: boolean;
}

export interface FirestoreNotice {
  id: string;
  type: string;
  title: string;
  summary: string;
  authorityName: string;
  stateCode: string;
  sourceUrl: string;
  publishedAtIso: string;
  retrievedAtIso: string;
  verificationStatus: 'VERIFIED' | 'PUBLISHED' | 'ARCHIVED' | 'WITHDRAWN';
  revisionNumber: number;
  relatedRecruitmentId: string | null;
  isMachineTranslated: boolean;
}

export interface FirestoreCalendarEvent {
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

export interface FirestoreAuthority {
  id: string;
  code: string;
  name: string;
  category: string;
  stateCode: string;
  officialWebsiteUrl: string;
}

export interface FirestoreRadarSnapshot {
  generatedAtIso?: string;
  latestDiscoveredNotices?: Array<{
    id: string;
    title: string;
    authorityCode: string;
    authorityName: string;
    officialUrl?: string;
    timestampIso?: string;
    statusBadge?: string;
  }>;
  latestPublishedVacancies?: Array<{ id: string; title: string; authorityCode: string }>;
}

function makeSafeDocId(prefix: string, raw: string): string {
  const slug = raw
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 48);
  const suffix = Date.now().toString(36);
  return `${prefix}-${slug || 'item'}-${suffix}`.slice(0, 120);
}

function normalizeOptionalHttpsUrl(raw?: string | null): string | null {
  const trimmed = raw?.trim() ?? '';
  if (!trimmed) return null;
  if (!trimmed.startsWith('https://')) {
    throw new Error(`URL must start with https:// (got "${trimmed}")`);
  }
  return trimmed.slice(0, 600);
}

export async function listFirestoreRecruitments(): Promise<FirestoreRecruitment[]> {
  const db = getFirebaseDb();
  const q = query(
    collection(db, 'recruitments'),
    where('verificationStatus', 'in', ['VERIFIED', 'PUBLISHED']),
  );
  const snap = await getDocs(q);
  return snap.docs
    .map((d) => {
      const data = d.data();
      return {
        id: String(data.id ?? d.id),
        referenceNumber: String(data.referenceNumber ?? d.id),
        title: String(data.title ?? ''),
        authorityId: String(data.authorityId ?? data.authorityCode ?? ''),
        authorityCode: String(data.authorityCode ?? ''),
        authorityName: String(data.authorityName ?? ''),
        category: String(data.category ?? 'OTHER'),
        stateCodes: Array.isArray(data.stateCodes) ? data.stateCodes.map(String) : ['IN'],
        vacancyCount: typeof data.vacancyCount === 'number' ? data.vacancyCount : null,
        qualificationSummary:
          typeof data.qualificationSummary === 'string' ? data.qualificationSummary : null,
        ageLimitSummary: typeof data.ageLimitSummary === 'string' ? data.ageLimitSummary : null,
        categoryRelaxationsSummary:
          typeof data.categoryRelaxationsSummary === 'string'
            ? data.categoryRelaxationsSummary
            : null,
        applicationFeeSummary:
          typeof data.applicationFeeSummary === 'string' ? data.applicationFeeSummary : null,
        salarySummary: typeof data.salarySummary === 'string' ? data.salarySummary : null,
        selectionProcedure: Array.isArray(data.selectionProcedure)
          ? data.selectionProcedure.map(String)
          : [],
        openingDateIso: typeof data.openingDateIso === 'string' ? data.openingDateIso : null,
        closingDateIso: typeof data.closingDateIso === 'string' ? data.closingDateIso : null,
        examDateIso: typeof data.examDateIso === 'string' ? data.examDateIso : null,
        officialNotificationUrl:
          typeof data.officialNotificationUrl === 'string' ? data.officialNotificationUrl : null,
        officialApplicationUrl:
          typeof data.officialApplicationUrl === 'string' ? data.officialApplicationUrl : null,
        verificationStatus:
          (data.verificationStatus as FirestoreRecruitment['verificationStatus']) ?? 'PUBLISHED',
        lastVerifiedAtIso:
          typeof data.lastVerifiedAtIso === 'string' ? data.lastVerifiedAtIso : null,
        revisionNumber: typeof data.revisionNumber === 'number' ? data.revisionNumber : 1,
        revisionNotes: typeof data.revisionNotes === 'string' ? data.revisionNotes : null,
        isMachineTranslated: Boolean(data.isMachineTranslated),
      };
    })
    .sort((a, b) => (b.lastVerifiedAtIso ?? '').localeCompare(a.lastVerifiedAtIso ?? ''));
}

export async function publishFirestoreRecruitment(input: {
  title: string;
  referenceNumber: string;
  authorityCode: string;
  authorityName: string;
  category: string;
  stateCodes: string[];
  vacancyCount?: number | null;
  qualificationSummary?: string;
  ageLimitSummary?: string;
  categoryRelaxationsSummary?: string;
  applicationFeeSummary?: string;
  salarySummary?: string;
  selectionProcedure?: string[];
  openingDateIso?: string;
  closingDateIso?: string;
  examDateIso?: string;
  officialNotificationUrl?: string;
  officialApplicationUrl?: string;
  verificationStatus?: 'VERIFIED' | 'PUBLISHED';
}): Promise<FirestoreRecruitment> {
  const db = getFirebaseDb();
  const title = input.title.trim();
  const referenceNumber = input.referenceNumber.trim();
  const authorityCode = input.authorityCode.trim().toUpperCase();
  const authorityName = input.authorityName.trim();
  if (title.length < 3) throw new Error('Title must be at least 3 characters.');
  if (!referenceNumber) throw new Error('Reference number is required.');
  if (!authorityCode || authorityName.length < 2) {
    throw new Error('Authority code and authority name are required.');
  }

  const notifUrl = normalizeOptionalHttpsUrl(input.officialNotificationUrl);
  const applyUrl = normalizeOptionalHttpsUrl(input.officialApplicationUrl);
  const stateCodes = input.stateCodes
    .map((s) => s.trim().toUpperCase())
    .filter(Boolean);
  const normalizedStates = stateCodes.length > 0 ? stateCodes : ['IN'];
  const id = makeSafeDocId('rec', `${authorityCode}-${referenceNumber}`);
  const nowIso = new Date().toISOString();

  const record: FirestoreRecruitment = {
    id,
    referenceNumber: referenceNumber.slice(0, 120),
    title: title.slice(0, 300),
    authorityId: authorityCode.slice(0, 120),
    authorityCode: authorityCode.slice(0, 40),
    authorityName: authorityName.slice(0, 200),
    category: (input.category || 'OTHER').slice(0, 60),
    stateCodes: normalizedStates.slice(0, 40),
    vacancyCount:
      typeof input.vacancyCount === 'number' && !Number.isNaN(input.vacancyCount)
        ? Math.max(0, Math.floor(input.vacancyCount))
        : null,
    qualificationSummary: input.qualificationSummary?.trim().slice(0, 500) || null,
    ageLimitSummary: input.ageLimitSummary?.trim().slice(0, 200) || null,
    categoryRelaxationsSummary:
      input.categoryRelaxationsSummary?.trim().slice(0, 400) || null,
    applicationFeeSummary: input.applicationFeeSummary?.trim().slice(0, 400) || null,
    salarySummary: input.salarySummary?.trim().slice(0, 240) || null,
    selectionProcedure: (input.selectionProcedure ?? []).slice(0, 20),
    openingDateIso: input.openingDateIso?.trim().slice(0, 40) || null,
    closingDateIso: input.closingDateIso?.trim().slice(0, 40) || null,
    examDateIso: input.examDateIso?.trim().slice(0, 40) || null,
    officialNotificationUrl: notifUrl,
    officialApplicationUrl: applyUrl,
    verificationStatus: input.verificationStatus ?? 'PUBLISHED',
    lastVerifiedAtIso: nowIso,
    revisionNumber: 1,
    revisionNotes: null,
    isMachineTranslated: false,
  };

  await setDoc(doc(db, 'recruitments', id), {
    ...record,
    updatedAt: serverTimestamp(),
  });
  return record;
}

export async function deleteFirestoreRecruitment(id: string): Promise<void> {
  const db = getFirebaseDb();
  await deleteDoc(doc(db, 'recruitments', id));
}

export async function listFirestoreNotices(): Promise<FirestoreNotice[]> {
  const db = getFirebaseDb();
  const q = query(
    collection(db, 'news_notices'),
    where('verificationStatus', 'in', ['VERIFIED', 'PUBLISHED']),
  );
  const snap = await getDocs(q);
  return snap.docs
    .map((d) => {
      const data = d.data();
      return {
        id: String(data.id ?? d.id),
        type: String(data.type ?? 'ANNOUNCEMENT'),
        title: String(data.title ?? ''),
        summary: String(data.summary ?? ''),
        authorityName: String(data.authorityName ?? ''),
        stateCode: String(data.stateCode ?? 'IN'),
        sourceUrl: String(data.sourceUrl ?? ''),
        publishedAtIso: String(data.publishedAtIso ?? ''),
        retrievedAtIso: String(data.retrievedAtIso ?? ''),
        verificationStatus:
          (data.verificationStatus as FirestoreNotice['verificationStatus']) ?? 'PUBLISHED',
        revisionNumber: typeof data.revisionNumber === 'number' ? data.revisionNumber : 1,
        relatedRecruitmentId:
          typeof data.relatedRecruitmentId === 'string' ? data.relatedRecruitmentId : null,
        isMachineTranslated: Boolean(data.isMachineTranslated),
      };
    })
    .sort((a, b) => b.publishedAtIso.localeCompare(a.publishedAtIso));
}

export async function publishFirestoreNotice(input: {
  type: string;
  title: string;
  summary: string;
  authorityName: string;
  stateCode: string;
  sourceUrl: string;
  relatedRecruitmentId?: string;
}): Promise<FirestoreNotice> {
  const db = getFirebaseDb();
  const title = input.title.trim();
  const summary = input.summary.trim();
  const authorityName = input.authorityName.trim();
  const stateCode = (input.stateCode.trim().toUpperCase() || 'IN').slice(0, 10);
  const sourceUrl = normalizeOptionalHttpsUrl(input.sourceUrl);

  if (title.length < 3) throw new Error('Notice title must be at least 3 characters.');
  if (!summary) throw new Error('Summary is required.');
  if (!authorityName) throw new Error('Authority name is required.');
  if (!sourceUrl) throw new Error('Official source URL (https://...) is required.');

  const nowIso = new Date().toISOString();
  const id = makeSafeDocId('notice', `${input.type}-${title}`);

  const record: FirestoreNotice = {
    id,
    type: input.type.trim().toUpperCase().slice(0, 40) || 'ANNOUNCEMENT',
    title: title.slice(0, 300),
    summary: summary.slice(0, 600),
    authorityName: authorityName.slice(0, 200),
    stateCode,
    sourceUrl,
    publishedAtIso: nowIso,
    retrievedAtIso: nowIso,
    verificationStatus: 'PUBLISHED',
    revisionNumber: 1,
    relatedRecruitmentId: input.relatedRecruitmentId?.trim().slice(0, 120) || null,
    isMachineTranslated: false,
  };

  await setDoc(doc(db, 'news_notices', id), {
    ...record,
    updatedAt: serverTimestamp(),
  });
  return record;
}

export async function deleteFirestoreNotice(id: string): Promise<void> {
  const db = getFirebaseDb();
  await deleteDoc(doc(db, 'news_notices', id));
}

export async function listFirestoreCalendarEvents(): Promise<FirestoreCalendarEvent[]> {
  const db = getFirebaseDb();
  const snap = await getDocs(collection(db, 'exam_calendar_events'));
  return snap.docs
    .map((d) => {
      const data = d.data();
      return {
        id: String(data.id ?? d.id),
        recruitmentId: String(data.recruitmentId ?? ''),
        recruitmentTitle: String(data.recruitmentTitle ?? ''),
        authorityCode: String(data.authorityCode ?? ''),
        authorityName: String(data.authorityName ?? ''),
        eventType: String(data.eventType ?? 'EXAM_DATE'),
        title: String(data.title ?? ''),
        startsAtIso: String(data.startsAtIso ?? ''),
        endsAtIso: typeof data.endsAtIso === 'string' ? data.endsAtIso : null,
        isCancelled: Boolean(data.isCancelled),
        revisionNumber: typeof data.revisionNumber === 'number' ? data.revisionNumber : 1,
        officialUrl: typeof data.officialUrl === 'string' ? data.officialUrl : null,
      };
    })
    .sort((a, b) => a.startsAtIso.localeCompare(b.startsAtIso));
}

export async function publishFirestoreCalendarEvent(input: {
  recruitmentId: string;
  recruitmentTitle: string;
  authorityCode: string;
  authorityName: string;
  eventType: string;
  title: string;
  startsAtIso: string;
  endsAtIso?: string;
  officialUrl?: string;
  isCancelled?: boolean;
}): Promise<FirestoreCalendarEvent> {
  const db = getFirebaseDb();
  const title = input.title.trim();
  const recruitmentTitle = input.recruitmentTitle.trim() || title;
  const authorityCode = input.authorityCode.trim().toUpperCase();
  const authorityName = input.authorityName.trim();
  const startsAtIso = input.startsAtIso.trim();

  if (title.length < 2) throw new Error('Event title is required.');
  if (!authorityCode || !authorityName) throw new Error('Authority code and name are required.');
  if (startsAtIso.length < 10) throw new Error('Start date (YYYY-MM-DD) is required.');

  const officialUrl = normalizeOptionalHttpsUrl(input.officialUrl);
  const id = makeSafeDocId('cal', `${authorityCode}-${title}`);

  const record: FirestoreCalendarEvent = {
    id,
    recruitmentId: (input.recruitmentId.trim() || id).slice(0, 120),
    recruitmentTitle: recruitmentTitle.slice(0, 300),
    authorityCode: authorityCode.slice(0, 40),
    authorityName: authorityName.slice(0, 200),
    eventType: (input.eventType.trim().toUpperCase() || 'EXAM_DATE').slice(0, 60),
    title: title.slice(0, 300),
    startsAtIso: startsAtIso.slice(0, 40),
    endsAtIso: input.endsAtIso?.trim().slice(0, 40) || null,
    isCancelled: Boolean(input.isCancelled),
    revisionNumber: 1,
    officialUrl,
  };

  await setDoc(doc(db, 'exam_calendar_events', id), {
    ...record,
    updatedAt: serverTimestamp(),
  });
  return record;
}

export async function deleteFirestoreCalendarEvent(id: string): Promise<void> {
  const db = getFirebaseDb();
  await deleteDoc(doc(db, 'exam_calendar_events', id));
}

export async function listFirestoreAuthorities(): Promise<FirestoreAuthority[]> {
  const db = getFirebaseDb();
  const snap = await getDocs(collection(db, 'authorities'));
  return snap.docs
    .map((d) => {
      const data = d.data();
      return {
        id: String(data.id ?? d.id),
        code: String(data.code ?? d.id),
        name: String(data.name ?? ''),
        category: String(data.category ?? 'OTHER'),
        stateCode: String(data.stateCode ?? 'IN'),
        officialWebsiteUrl: String(data.officialWebsiteUrl ?? ''),
      };
    })
    .sort((a, b) => a.code.localeCompare(b.code));
}

export async function saveFirestoreAuthority(input: {
  code: string;
  name: string;
  category: string;
  stateCode: string;
  officialWebsiteUrl: string;
}): Promise<FirestoreAuthority> {
  const db = getFirebaseDb();
  const code = input.code.trim().toUpperCase();
  const name = input.name.trim();
  const officialWebsiteUrl = normalizeOptionalHttpsUrl(input.officialWebsiteUrl);
  if (!code || !name) throw new Error('Authority code and name are required.');
  if (!officialWebsiteUrl) throw new Error('Official website URL (https://...) is required.');

  const record: FirestoreAuthority = {
    id: code,
    code,
    name,
    category: input.category.trim().toUpperCase() || 'OTHER',
    stateCode: input.stateCode.trim().toUpperCase() || 'IN',
    officialWebsiteUrl,
  };
  await setDoc(doc(db, 'authorities', code), record, { merge: true });
  return record;
}

export async function deleteFirestoreAuthority(code: string): Promise<void> {
  const db = getFirebaseDb();
  await deleteDoc(doc(db, 'authorities', code));
}

export async function seedFirestoreAuthorities(
  authorities: Array<{
    code: string;
    name: string;
    category: string;
    stateCode: string;
    officialWebsiteUrl: string;
  }>,
): Promise<number> {
  const db = getFirebaseDb();
  const batch = writeBatch(db);
  let count = 0;
  for (const a of authorities) {
    const code = a.code.trim().toUpperCase();
    if (!code || !a.officialWebsiteUrl.startsWith('https://')) continue;
    batch.set(
      doc(db, 'authorities', code),
      {
        id: code,
        code,
        name: a.name.trim(),
        category: a.category.trim().toUpperCase() || 'OTHER',
        stateCode: a.stateCode.trim().toUpperCase() || 'IN',
        officialWebsiteUrl: a.officialWebsiteUrl.trim(),
      },
      { merge: true },
    );
    count++;
  }
  await batch.commit();
  return count;
}

export async function getFirestoreLiveRadar(): Promise<FirestoreRadarSnapshot | null> {
  const db = getFirebaseDb();
  const snap = await getDoc(doc(db, 'live_radar', 'latest'));
  if (!snap.exists()) return null;
  return snap.data() as FirestoreRadarSnapshot;
}

export async function rebuildLiveRadarInFirestore(
  recruitments: FirestoreRecruitment[],
  notices: FirestoreNotice[],
  events: FirestoreCalendarEvent[],
): Promise<void> {
  const db = getFirebaseDb();
  const nowIso = new Date().toISOString();

  const toVacancyItem = (r: FirestoreRecruitment) => ({
    id: r.id,
    title: r.title,
    authorityCode: r.authorityCode,
    authorityName: r.authorityName,
    stateCodes: r.stateCodes,
    statusBadge: r.verificationStatus,
    isOfficiallyVerified: true,
    category: 'VACANCY',
    officialUrl: r.officialApplicationUrl || r.officialNotificationUrl || null,
    vacancyCount: r.vacancyCount,
    closingDateIso: r.closingDateIso,
    timestampIso: r.lastVerifiedAtIso || nowIso,
    note: `Ref: ${r.referenceNumber}`,
  });

  const toNoticeItem = (n: FirestoreNotice) => ({
    id: n.id,
    title: n.title,
    authorityCode: n.authorityName.slice(0, 12).toUpperCase(),
    authorityName: n.authorityName,
    stateCodes: [n.stateCode],
    statusBadge: n.verificationStatus,
    isOfficiallyVerified: true,
    category: n.type,
    officialUrl: n.sourceUrl,
    vacancyCount: null,
    closingDateIso: null,
    timestampIso: n.publishedAtIso,
    note: n.summary,
  });

  const stateMap = new Map<string, number>();
  for (const r of recruitments) {
    for (const sc of r.stateCodes) {
      stateMap.set(sc, (stateMap.get(sc) ?? 0) + 1);
    }
  }

  await setDoc(
    doc(db, 'live_radar', 'latest'),
    {
      generatedAtIso: nowIso,
      latestPublishedVacancies: recruitments
        .filter((r) => r.verificationStatus === 'PUBLISHED')
        .slice(0, 20)
        .map(toVacancyItem),
      latestVerifiedRecruitments: recruitments
        .filter((r) => r.verificationStatus === 'VERIFIED')
        .slice(0, 20)
        .map(toVacancyItem),
      closingSoonApplications: recruitments
        .filter((r) => Boolean(r.closingDateIso))
        .sort((a, b) => (a.closingDateIso ?? '').localeCompare(b.closingDateIso ?? ''))
        .slice(0, 10)
        .map(toVacancyItem),
      latestResults: notices
        .filter((n) => n.type === 'RESULT' || n.type === 'MERIT_LIST')
        .slice(0, 15)
        .map(toNoticeItem),
      latestAdmitCards: notices
        .filter((n) => n.type === 'ADMIT_CARD')
        .slice(0, 15)
        .map(toNoticeItem),
      recentAnswerKeys: notices
        .filter((n) => n.type === 'ANSWER_KEY')
        .slice(0, 15)
        .map(toNoticeItem),
      examPostponements: events
        .filter((e) => e.eventType === 'EXAM_POSTPONEMENT' || e.isCancelled)
        .slice(0, 15)
        .map((ev) => ({
          id: ev.id,
          title: ev.title,
          authorityCode: ev.authorityCode,
          authorityName: ev.authorityName,
          stateCodes: ['IN'],
          statusBadge: 'PUBLISHED',
          isOfficiallyVerified: true,
          category: ev.eventType,
          officialUrl: ev.officialUrl,
          vacancyCount: null,
          closingDateIso: ev.startsAtIso,
          timestampIso: ev.startsAtIso,
          note: ev.isCancelled ? 'Cancelled' : 'Exam Postponed / Rescheduled',
        })),
      stateActivity: Array.from(stateMap.entries())
        .sort((a, b) => b[1] - a[1])
        .map(([stateCode, verifiedRecruitments]) => ({
          stateCode,
          verifiedRecruitments,
          discoveredNotices: 0,
        })),
    },
    { merge: true },
  );
}
