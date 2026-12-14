'use client';

import { useRouter, useSearchParams } from 'next/navigation';
import { Suspense, useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import { AutoFetchPanel } from '@/components/AutoFetchPanel';
import { useFirebaseAdmin } from '@/components/FirebaseAdminProvider';
import {
  AUTHORITY_CATEGORIES,
  CALENDAR_EVENT_TYPES,
  NOTICE_MODULE_TYPES,
  deleteFirestoreAuthority,
  deleteFirestoreCalendarEvent,
  deleteFirestoreNotice,
  deleteFirestoreRecruitment,
  getFirestoreLiveRadar,
  listFirestoreAuthorities,
  listFirestoreCalendarEvents,
  listFirestoreNotices,
  listFirestoreRecruitments,
  publishFirestoreCalendarEvent,
  publishFirestoreNotice,
  publishFirestoreRecruitment,
  rebuildLiveRadarInFirestore,
  saveFirestoreAuthority,
  seedFirestoreAuthorities,
  type FirestoreAuthority,
  type FirestoreCalendarEvent,
  type FirestoreNotice,
  type FirestoreRecruitment,
} from '@/lib/firestore-admin';
import type {
  AutoFetchedExamDetails,
  DiscoveredExamItem,
  OfficialAuthoritySeed,
} from '@/lib/server/exam-auto-fetcher';

type AdminTab = 'autofetch' | 'recruitments' | 'notices' | 'calendar' | 'authorities';

const VALID_TABS: AdminTab[] = [
  'autofetch',
  'recruitments',
  'notices',
  'calendar',
  'authorities',
];

function AdminControlCenterInner() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const { identity } = useFirebaseAdmin();

  const tabParam = searchParams.get('tab') as AdminTab | null;
  const activeTab: AdminTab =
    tabParam && VALID_TABS.includes(tabParam) ? tabParam : 'autofetch';

  function switchTab(next: AdminTab) {
    router.replace(`/?tab=${next}`, { scroll: false });
  }

  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [banner, setBanner] = useState<{ tone: 'success' | 'error'; text: string } | null>(null);

  const [recruitments, setRecruitments] = useState<FirestoreRecruitment[]>([]);
  const [notices, setNotices] = useState<FirestoreNotice[]>([]);
  const [events, setEvents] = useState<FirestoreCalendarEvent[]>([]);
  const [authorities, setAuthorities] = useState<FirestoreAuthority[]>([]);
  const [lastSyncedAt, setLastSyncedAt] = useState<string | null>(null);

  // Manual Recruitment form
  const [recForm, setRecForm] = useState({
    title: '',
    referenceNumber: '',
    authorityCode: 'SSC',
    authorityName: 'Staff Selection Commission',
    category: 'SSC',
    stateCodes: 'IN',
    vacancyCount: '',
    closingDateIso: '',
    openingDateIso: '',
    examDateIso: '',
    qualificationSummary: '',
    ageLimitSummary: '',
    categoryRelaxationsSummary: '',
    applicationFeeSummary: '',
    salarySummary: '',
    selectionProcedure: '',
    officialNotificationUrl: '',
    officialApplicationUrl: '',
  });

  // Notice form
  const [noticeForm, setNoticeForm] = useState({
    type: 'ADMIT_CARD',
    title: '',
    authorityName: '',
    stateCode: 'IN',
    sourceUrl: '',
    summary: '',
  });

  // Calendar form
  const [eventForm, setEventForm] = useState({
    title: '',
    authorityCode: 'SSC',
    authorityName: 'Staff Selection Commission',
    eventType: 'EXAM_DATE',
    startsAtIso: '',
    endsAtIso: '',
    officialUrl: '',
    isCancelled: false,
  });

  // Authority form
  const [authForm, setAuthForm] = useState({
    code: '',
    name: '',
    category: 'STATE_PSC',
    stateCode: 'CG',
    officialWebsiteUrl: '',
  });

  const existingUrls = useMemo(() => {
    const urls = new Set<string>();
    for (const r of recruitments) {
      if (r.officialNotificationUrl) urls.add(r.officialNotificationUrl);
      if (r.officialApplicationUrl) urls.add(r.officialApplicationUrl);
    }
    for (const n of notices) {
      if (n.sourceUrl) urls.add(n.sourceUrl);
    }
    return urls;
  }, [recruitments, notices]);

  const loadAllData = useCallback(async () => {
    setLoading(true);
    try {
      const [recs, nots, evs, auths, radarSnap] = await Promise.all([
        listFirestoreRecruitments(),
        listFirestoreNotices(),
        listFirestoreCalendarEvents(),
        listFirestoreAuthorities(),
        getFirestoreLiveRadar(),
      ]);
      setRecruitments(recs);
      setNotices(nots);
      setEvents(evs);
      setAuthorities(auths);
      setLastSyncedAt(radarSnap?.generatedAtIso ?? null);
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Could not load your saved exams.',
      });
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (!identity) return;
    void loadAllData();
  }, [identity, loadAllData]);

  async function syncAppFeed(
    nextRecs: FirestoreRecruitment[],
    nextNotices: FirestoreNotice[],
    nextEvents: FirestoreCalendarEvent[],
  ) {
    await rebuildLiveRadarInFirestore(nextRecs, nextNotices, nextEvents);
    setLastSyncedAt(new Date().toISOString());
  }

  async function handlePublishExtracted(
    details: AutoFetchedExamDetails,
    mode: 'AUTO' | 'RECRUITMENT' | 'NOTICE',
  ) {
    setBusy(true);
    setBanner(null);
    try {
      const target = mode === 'AUTO' ? details.suggestedTarget : mode;
      let nextRecs = recruitments;
      let nextNotices = notices;
      let nextEvents = events;

      if (target === 'RECRUITMENT') {
        const savedRec = await publishFirestoreRecruitment({
          title: details.title,
          referenceNumber: details.referenceNumber,
          authorityCode: details.authorityCode,
          authorityName: details.authorityName,
          category: details.category,
          stateCodes: details.stateCodes,
          vacancyCount: details.vacancyCount,
          openingDateIso: details.openingDateIso ?? undefined,
          closingDateIso: details.closingDateIso ?? undefined,
          examDateIso: details.examDateIso ?? undefined,
          qualificationSummary: details.qualificationSummary ?? undefined,
          ageLimitSummary: details.ageLimitSummary ?? undefined,
          categoryRelaxationsSummary: details.categoryRelaxationsSummary ?? undefined,
          applicationFeeSummary: details.applicationFeeSummary ?? undefined,
          salarySummary: details.salarySummary ?? undefined,
          selectionProcedure: details.selectionProcedure,
          officialNotificationUrl: details.officialNotificationUrl,
          officialApplicationUrl: details.officialApplicationUrl ?? undefined,
        });
        nextRecs = [savedRec, ...recruitments];
        setRecruitments(nextRecs);

        const autoCalDate = details.examDateIso || details.closingDateIso;
        if (autoCalDate) {
          const savedEv = await publishFirestoreCalendarEvent({
            recruitmentId: savedRec.id,
            recruitmentTitle: savedRec.title,
            authorityCode: savedRec.authorityCode,
            authorityName: savedRec.authorityName,
            eventType: details.examDateIso ? 'EXAM_DATE' : 'APPLICATION_DEADLINE',
            title: details.examDateIso
              ? `${savedRec.title} — Exam Date`
              : `${savedRec.title} — Last Date to Apply`,
            startsAtIso: autoCalDate,
            officialUrl:
              savedRec.officialApplicationUrl || savedRec.officialNotificationUrl || undefined,
          });
          nextEvents = [...events, savedEv].sort((a, b) =>
            a.startsAtIso.localeCompare(b.startsAtIso),
          );
          setEvents(nextEvents);
        }

        await syncAppFeed(nextRecs, nextNotices, nextEvents);
        setBanner({
          tone: 'success',
          text: `Added "${savedRec.title}" to your app! Students can now see it under Published Exams${autoCalDate ? ' and Exam Calendar' : ''}.`,
        });
      } else {
        const savedNotice = await publishFirestoreNotice({
          type: details.noticeType,
          title: details.title,
          summary: details.summary,
          authorityName: details.authorityName,
          stateCode: details.stateCodes[0] || 'IN',
          sourceUrl: details.officialNotificationUrl || details.sourceUrl,
        });
        nextNotices = [savedNotice, ...notices];
        setNotices(nextNotices);
        await syncAppFeed(nextRecs, nextNotices, nextEvents);
        setBanner({
          tone: 'success',
          text: `Added "${savedNotice.title}" to Admit Cards & Results in your app!`,
        });
      }
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Could not add exam.',
      });
      throw err;
    } finally {
      setBusy(false);
    }
  }

  function handleLoadIntoForm(details: AutoFetchedExamDetails) {
    setRecForm({
      title: details.title,
      referenceNumber: details.referenceNumber,
      authorityCode: details.authorityCode,
      authorityName: details.authorityName,
      category: details.category,
      stateCodes: details.stateCodes.join(', '),
      vacancyCount: details.vacancyCount ? String(details.vacancyCount) : '',
      openingDateIso: details.openingDateIso ?? '',
      closingDateIso: details.closingDateIso ?? '',
      examDateIso: details.examDateIso ?? '',
      qualificationSummary: details.qualificationSummary ?? '',
      ageLimitSummary: details.ageLimitSummary ?? '',
      categoryRelaxationsSummary: details.categoryRelaxationsSummary ?? '',
      applicationFeeSummary: details.applicationFeeSummary ?? '',
      salarySummary: details.salarySummary ?? '',
      selectionProcedure: details.selectionProcedure.join(', '),
      officialNotificationUrl: details.officialNotificationUrl,
      officialApplicationUrl: details.officialApplicationUrl ?? '',
    });
    switchTab('recruitments');
    setBanner({
      tone: 'success',
      text: `Details filled into the form below — check them and click "Publish Exam".`,
    });
  }

  async function handleQuickAddNotice(item: DiscoveredExamItem) {
    setBusy(true);
    setBanner(null);
    try {
      const saved = await publishFirestoreNotice({
        type: item.noticeType,
        title: item.title,
        summary: item.summary,
        authorityName: item.authorityName,
        stateCode: item.stateCodes[0] || 'IN',
        sourceUrl: item.url,
      });
      const nextNotices = [saved, ...notices];
      setNotices(nextNotices);
      await syncAppFeed(recruitments, nextNotices, events);
      setBanner({
        tone: 'success',
        text: `Added "${saved.title}" to your app!`,
      });
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Could not add notice.',
      });
      throw err;
    } finally {
      setBusy(false);
    }
  }

  async function handlePublishRecruitment(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setBanner(null);
    try {
      const saved = await publishFirestoreRecruitment({
        title: recForm.title,
        referenceNumber: recForm.referenceNumber,
        authorityCode: recForm.authorityCode,
        authorityName: recForm.authorityName,
        category: recForm.category,
        stateCodes: recForm.stateCodes
          .split(',')
          .map((s) => s.trim())
          .filter(Boolean),
        vacancyCount: recForm.vacancyCount ? Number(recForm.vacancyCount) : null,
        openingDateIso: recForm.openingDateIso || undefined,
        closingDateIso: recForm.closingDateIso || undefined,
        examDateIso: recForm.examDateIso || undefined,
        qualificationSummary: recForm.qualificationSummary || undefined,
        ageLimitSummary: recForm.ageLimitSummary || undefined,
        categoryRelaxationsSummary: recForm.categoryRelaxationsSummary || undefined,
        applicationFeeSummary: recForm.applicationFeeSummary || undefined,
        salarySummary: recForm.salarySummary || undefined,
        selectionProcedure: recForm.selectionProcedure
          .split(',')
          .map((s) => s.trim())
          .filter(Boolean),
        officialNotificationUrl: recForm.officialNotificationUrl || undefined,
        officialApplicationUrl: recForm.officialApplicationUrl || undefined,
      });
      const nextRecs = [saved, ...recruitments];
      setRecruitments(nextRecs);
      await syncAppFeed(nextRecs, notices, events);
      setRecForm((prev) => ({
        ...prev,
        title: '',
        referenceNumber: '',
        vacancyCount: '',
        qualificationSummary: '',
        ageLimitSummary: '',
        categoryRelaxationsSummary: '',
        applicationFeeSummary: '',
        salarySummary: '',
        selectionProcedure: '',
        officialNotificationUrl: '',
        officialApplicationUrl: '',
      }));
      setBanner({ tone: 'success', text: `Published "${saved.title}" to your app!` });
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Could not publish exam.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handleDeleteRecruitment(id: string) {
    setBusy(true);
    setBanner(null);
    try {
      await deleteFirestoreRecruitment(id);
      const nextRecs = recruitments.filter((r) => r.id !== id);
      setRecruitments(nextRecs);
      await syncAppFeed(nextRecs, notices, events);
      setBanner({ tone: 'success', text: 'Exam removed from app.' });
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Could not delete exam.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handlePublishNotice(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setBanner(null);
    try {
      const saved = await publishFirestoreNotice(noticeForm);
      const nextNotices = [saved, ...notices];
      setNotices(nextNotices);
      await syncAppFeed(recruitments, nextNotices, events);
      setNoticeForm((prev) => ({ ...prev, title: '', sourceUrl: '', summary: '' }));
      setBanner({ tone: 'success', text: `Published "${saved.title}" to your app!` });
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Could not publish notice.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handleDeleteNotice(id: string) {
    setBusy(true);
    setBanner(null);
    try {
      await deleteFirestoreNotice(id);
      const nextNotices = notices.filter((n) => n.id !== id);
      setNotices(nextNotices);
      await syncAppFeed(recruitments, nextNotices, events);
      setBanner({ tone: 'success', text: 'Notice removed from app.' });
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Could not delete notice.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handlePublishCalendarEvent(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setBanner(null);
    try {
      const saved = await publishFirestoreCalendarEvent({
        recruitmentId: '',
        recruitmentTitle: eventForm.title,
        authorityCode: eventForm.authorityCode,
        authorityName: eventForm.authorityName,
        eventType: eventForm.eventType,
        title: eventForm.title,
        startsAtIso: eventForm.startsAtIso,
        endsAtIso: eventForm.endsAtIso || undefined,
        officialUrl: eventForm.officialUrl || undefined,
        isCancelled: eventForm.isCancelled,
      });
      const nextEvents = [...events, saved].sort((a, b) =>
        a.startsAtIso.localeCompare(b.startsAtIso),
      );
      setEvents(nextEvents);
      await syncAppFeed(recruitments, notices, nextEvents);
      setEventForm((prev) => ({
        ...prev,
        title: '',
        startsAtIso: '',
        endsAtIso: '',
        officialUrl: '',
        isCancelled: false,
      }));
      setBanner({ tone: 'success', text: `Added "${saved.title}" to Exam Calendar!` });
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Could not save calendar event.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handleDeleteCalendarEvent(id: string) {
    setBusy(true);
    setBanner(null);
    try {
      await deleteFirestoreCalendarEvent(id);
      const nextEvents = events.filter((ev) => ev.id !== id);
      setEvents(nextEvents);
      await syncAppFeed(recruitments, notices, nextEvents);
      setBanner({ tone: 'success', text: 'Calendar date removed.' });
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Could not delete event.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handleSaveAuthority(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setBanner(null);
    try {
      const saved = await saveFirestoreAuthority(authForm);
      setAuthorities((prev) =>
        [...prev.filter((a) => a.code !== saved.code), saved].sort((a, b) =>
          a.code.localeCompare(b.code),
        ),
      );
      setAuthForm({
        code: '',
        name: '',
        category: 'STATE_PSC',
        stateCode: 'CG',
        officialWebsiteUrl: '',
      });
      setBanner({ tone: 'success', text: `Saved exam board "${saved.code}".` });
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Could not save exam board.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handleSeedAllAuthorities() {
    setBusy(true);
    setBanner(null);
    try {
      const res = await fetch('/api/auto-fetch/portals');
      const data = (await res.json()) as { authorities?: OfficialAuthoritySeed[] };
      const list = data.authorities ?? [];
      if (list.length === 0) throw new Error('Exam board list not found.');
      const count = await seedFirestoreAuthorities(list);
      setAuthorities(await listFirestoreAuthorities());
      setBanner({
        tone: 'success',
        text: `Added all ${count} official Indian exam boards (UPSC, SSC, RRB, CGPSC, State PSCs, etc.) to your app!`,
      });
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Could not add exam boards.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handleDeleteAuthority(code: string) {
    setBusy(true);
    setBanner(null);
    try {
      await deleteFirestoreAuthority(code);
      setAuthorities((prev) => prev.filter((a) => a.code !== code));
      setBanner({ tone: 'success', text: `Removed exam board "${code}".` });
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Could not remove exam board.',
      });
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="space-y-6">
      {/* Clear Hero Header */}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-extrabold text-slate-900">
            Manage Exams for StudentHelper App
          </h1>
          <p className="mt-1 text-sm text-slate-600">
            Fetch official exam details automatically and publish them straight to your Android
            app.
            {lastSyncedAt && (
              <span className="ml-2 text-xs text-slate-400">
                (Last updated {new Date(lastSyncedAt).toLocaleTimeString()})
              </span>
            )}
          </p>
        </div>

        <button
          type="button"
          disabled={busy || loading}
          onClick={() => {
            void loadAllData();
          }}
          className="rounded-xl border border-slate-300 bg-white px-4 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50 disabled:opacity-50"
        >
          {loading ? 'Refreshing…' : 'Refresh Data'}
        </button>
      </div>

      {/* Feedback Banner */}
      {banner && (
        <div
          className={`flex items-center justify-between rounded-xl border px-4 py-3.5 text-sm font-medium ${
            banner.tone === 'success'
              ? 'border-emerald-200 bg-emerald-50 text-emerald-900'
              : 'border-red-200 bg-red-50 text-red-900'
          }`}
        >
          <span>{banner.text}</span>
          <button
            type="button"
            onClick={() => setBanner(null)}
            className="ml-4 text-xs font-bold opacity-70 hover:opacity-100"
          >
            ✕
          </button>
        </div>
      )}

      {/* Clickable Summary Cards */}
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
        <StatCard
          label="Published Exams"
          value={loading ? '…' : String(recruitments.length)}
          active={activeTab === 'recruitments'}
          accent="blue"
          onClick={() => switchTab('recruitments')}
        />
        <StatCard
          label="Admit Cards & Results"
          value={loading ? '…' : String(notices.length)}
          active={activeTab === 'notices'}
          accent="green"
          onClick={() => switchTab('notices')}
        />
        <StatCard
          label="Exam Calendar Dates"
          value={loading ? '…' : String(events.length)}
          active={activeTab === 'calendar'}
          accent="amber"
          onClick={() => switchTab('calendar')}
        />
        <StatCard
          label="Exam Boards"
          value={loading ? '…' : String(authorities.length)}
          active={activeTab === 'authorities'}
          accent="slate"
          onClick={() => switchTab('authorities')}
        />
      </div>

      {/* Section Content */}
      {activeTab === 'autofetch' && (
        <AutoFetchPanel
          existingUrls={existingUrls}
          onPublishExtracted={handlePublishExtracted}
          onLoadIntoForm={handleLoadIntoForm}
          onQuickAddNotice={handleQuickAddNotice}
        />
      )}

      {/* PUBLISHED EXAMS */}
      {activeTab === 'recruitments' && (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-5">
          <form
            onSubmit={handlePublishRecruitment}
            className="space-y-3 rounded-2xl border border-slate-200 bg-white p-5 lg:col-span-2"
          >
            <div className="flex items-center justify-between gap-2">
              <h2 className="text-base font-bold text-slate-900">Add Exam Manually</h2>
              <button
                type="button"
                onClick={() => switchTab('autofetch')}
                className="text-xs font-bold text-blue-600 hover:underline"
              >
                Use Auto-Fetch →
              </button>
            </div>

            <Field
              label="Exam Name *"
              required
              value={recForm.title}
              onChange={(v) => setRecForm({ ...recForm, title: v })}
              placeholder="e.g. SSC CGL 2026 Examination"
            />
            <div className="grid grid-cols-2 gap-3">
              <Field
                label="Advt / Notice No *"
                required
                value={recForm.referenceNumber}
                onChange={(v) => setRecForm({ ...recForm, referenceNumber: v })}
                placeholder="e.g. 01/2026"
              />
              <Field
                label="Board Short Code *"
                required
                value={recForm.authorityCode}
                onChange={(v) => setRecForm({ ...recForm, authorityCode: v })}
                placeholder="SSC / CGPSC"
              />
            </div>
            <Field
              label="Exam Board Full Name *"
              required
              value={recForm.authorityName}
              onChange={(v) => setRecForm({ ...recForm, authorityName: v })}
              placeholder="Staff Selection Commission"
            />
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-semibold text-slate-700">Category *</label>
                <select
                  value={recForm.category}
                  onChange={(e) => setRecForm({ ...recForm, category: e.target.value })}
                  className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs"
                >
                  {AUTHORITY_CATEGORIES.map((cat) => (
                    <option key={cat} value={cat}>
                      {cat}
                    </option>
                  ))}
                </select>
              </div>
              <Field
                label="State (IN = All India)"
                value={recForm.stateCodes}
                onChange={(v) => setRecForm({ ...recForm, stateCodes: v })}
                placeholder="IN or CG"
              />
            </div>
            <div className="grid grid-cols-3 gap-2">
              <Field
                label="Total Posts"
                type="number"
                value={recForm.vacancyCount}
                onChange={(v) => setRecForm({ ...recForm, vacancyCount: v })}
                placeholder="1500"
              />
              <Field
                label="Apply Starts"
                type="date"
                value={recForm.openingDateIso}
                onChange={(v) => setRecForm({ ...recForm, openingDateIso: v })}
              />
              <Field
                label="Last Date"
                type="date"
                value={recForm.closingDateIso}
                onChange={(v) => setRecForm({ ...recForm, closingDateIso: v })}
              />
            </div>
            <div className="grid grid-cols-2 gap-3">
              <Field
                label="Exam Date"
                type="date"
                value={recForm.examDateIso}
                onChange={(v) => setRecForm({ ...recForm, examDateIso: v })}
              />
              <Field
                label="Age Limit"
                value={recForm.ageLimitSummary}
                onChange={(v) => setRecForm({ ...recForm, ageLimitSummary: v })}
                placeholder="18-32 years"
              />
            </div>
            <Field
              label="Qualification Needed"
              value={recForm.qualificationSummary}
              onChange={(v) => setRecForm({ ...recForm, qualificationSummary: v })}
              placeholder="Any Graduate"
            />
            <div className="grid grid-cols-2 gap-3">
              <Field
                label="Application Fee"
                value={recForm.applicationFeeSummary}
                onChange={(v) => setRecForm({ ...recForm, applicationFeeSummary: v })}
                placeholder="Gen: Rs.100, SC/ST: Nil"
              />
              <Field
                label="Salary"
                value={recForm.salarySummary}
                onChange={(v) => setRecForm({ ...recForm, salarySummary: v })}
                placeholder="Rs.44,900 - 1,42,400"
              />
            </div>
            <Field
              label="Official Notification Link (https://...)"
              value={recForm.officialNotificationUrl}
              onChange={(v) => setRecForm({ ...recForm, officialNotificationUrl: v })}
              placeholder="https://ssc.gov.in/..."
            />
            <Field
              label="Apply Online Link (https://...)"
              value={recForm.officialApplicationUrl}
              onChange={(v) => setRecForm({ ...recForm, officialApplicationUrl: v })}
              placeholder="https://ssc.gov.in/..."
            />

            <button
              type="submit"
              disabled={busy}
              className="w-full rounded-xl bg-blue-600 px-4 py-2.5 text-sm font-bold text-white hover:bg-blue-700 disabled:opacity-50"
            >
              {busy ? 'Publishing…' : 'Publish Exam to App'}
            </button>
          </form>

          <div className="space-y-3 rounded-2xl border border-slate-200 bg-white p-5 lg:col-span-3">
            <h2 className="text-base font-bold text-slate-900">
              Published Exams Live in App ({recruitments.length})
            </h2>
            {recruitments.length === 0 ? (
              <div className="rounded-xl border border-dashed border-slate-300 bg-slate-50 p-8 text-center">
                <p className="text-sm font-semibold text-slate-700">No exams published yet</p>
                <p className="mt-1 text-xs text-slate-500">
                  Use Auto-Fetch to pull real exams from official websites in seconds.
                </p>
                <button
                  type="button"
                  onClick={() => switchTab('autofetch')}
                  className="mt-4 rounded-xl bg-blue-600 px-4 py-2 text-xs font-bold text-white hover:bg-blue-700"
                >
                  Go to Auto-Fetch &amp; Add →
                </button>
              </div>
            ) : (
              <div className="divide-y divide-slate-100">
                {recruitments.map((r) => (
                  <div
                    key={r.id}
                    className="flex flex-wrap items-start justify-between gap-3 py-3.5"
                  >
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="rounded bg-blue-50 px-2 py-0.5 text-xs font-bold text-blue-700">
                          {r.authorityCode}
                        </span>
                        <span className="text-xs text-slate-500">
                          {r.stateCodes.join(', ')}
                          {r.vacancyCount ? ` • ${r.vacancyCount} posts` : ''}
                          {r.closingDateIso ? ` • Last Date: ${r.closingDateIso}` : ''}
                        </span>
                      </div>
                      <p className="mt-1 text-sm font-bold text-slate-900">{r.title}</p>
                      <p className="text-xs text-slate-500">
                        Advt: {r.referenceNumber} • {r.authorityName}
                      </p>
                      {(r.officialNotificationUrl || r.officialApplicationUrl) && (
                        <div className="mt-1.5 flex gap-3 text-xs font-semibold">
                          {r.officialNotificationUrl && (
                            <a
                              href={r.officialNotificationUrl}
                              target="_blank"
                              rel="noreferrer"
                              className="text-blue-600 hover:underline"
                            >
                              Notification ↗
                            </a>
                          )}
                          {r.officialApplicationUrl && (
                            <a
                              href={r.officialApplicationUrl}
                              target="_blank"
                              rel="noreferrer"
                              className="text-emerald-700 hover:underline"
                            >
                              Apply Link ↗
                            </a>
                          )}
                        </div>
                      )}
                    </div>
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => {
                        void handleDeleteRecruitment(r.id);
                      }}
                      className="rounded-lg border border-red-200 px-3 py-1.5 text-xs font-semibold text-red-700 hover:bg-red-50 disabled:opacity-50"
                    >
                      Remove
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {/* ADMIT CARDS & RESULTS */}
      {activeTab === 'notices' && (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-5">
          <form
            onSubmit={handlePublishNotice}
            className="space-y-3 rounded-2xl border border-slate-200 bg-white p-5 lg:col-span-2"
          >
            <h2 className="text-base font-bold text-slate-900">
              Add Admit Card, Result or Notice
            </h2>
            <div>
              <label className="block text-xs font-semibold text-slate-700">Type *</label>
              <select
                value={noticeForm.type}
                onChange={(e) => setNoticeForm({ ...noticeForm, type: e.target.value })}
                className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs"
              >
                {NOTICE_MODULE_TYPES.map((t) => (
                  <option key={t} value={t}>
                    {t.replace(/_/g, ' ')}
                  </option>
                ))}
              </select>
            </div>
            <Field
              label="Headline *"
              required
              value={noticeForm.title}
              onChange={(v) => setNoticeForm({ ...noticeForm, title: v })}
              placeholder="e.g. CGPSC Prelims Admit Card Out"
            />
            <div className="grid grid-cols-3 gap-2">
              <div className="col-span-2">
                <Field
                  label="Exam Board *"
                  required
                  value={noticeForm.authorityName}
                  onChange={(v) => setNoticeForm({ ...noticeForm, authorityName: v })}
                  placeholder="CGPSC"
                />
              </div>
              <Field
                label="State *"
                required
                value={noticeForm.stateCode}
                onChange={(v) => setNoticeForm({ ...noticeForm, stateCode: v })}
                placeholder="IN / CG"
              />
            </div>
            <Field
              label="Official Link (https://...) *"
              required
              value={noticeForm.sourceUrl}
              onChange={(v) => setNoticeForm({ ...noticeForm, sourceUrl: v })}
              placeholder="https://psc.cg.gov.in/..."
            />
            <div>
              <label className="block text-xs font-semibold text-slate-700">Short Summary *</label>
              <textarea
                required
                rows={3}
                value={noticeForm.summary}
                onChange={(e) => setNoticeForm({ ...noticeForm, summary: e.target.value })}
                placeholder="Brief details for students..."
                className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-xs"
              />
            </div>
            <button
              type="submit"
              disabled={busy}
              className="w-full rounded-xl bg-blue-600 px-4 py-2.5 text-sm font-bold text-white hover:bg-blue-700 disabled:opacity-50"
            >
              {busy ? 'Publishing…' : 'Publish to App'}
            </button>
          </form>

          <div className="space-y-3 rounded-2xl border border-slate-200 bg-white p-5 lg:col-span-3">
            <h2 className="text-base font-bold text-slate-900">
              Live Admit Cards, Results &amp; Notices ({notices.length})
            </h2>
            {notices.length === 0 ? (
              <p className="rounded-xl border border-dashed border-slate-300 bg-slate-50 p-8 text-center text-sm text-slate-500">
                Nothing published here yet. Add one on the left or use Auto-Fetch.
              </p>
            ) : (
              <div className="divide-y divide-slate-100">
                {notices.map((n) => (
                  <div
                    key={n.id}
                    className="flex flex-wrap items-start justify-between gap-3 py-3.5"
                  >
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="rounded bg-indigo-50 px-2 py-0.5 text-[11px] font-bold text-indigo-700">
                          {n.type.replace(/_/g, ' ')}
                        </span>
                        <span className="text-xs text-slate-500">
                          {n.authorityName} • {n.stateCode}
                        </span>
                      </div>
                      <p className="mt-1 text-sm font-bold text-slate-900">{n.title}</p>
                      <p className="mt-0.5 text-xs text-slate-600">{n.summary}</p>
                      <a
                        href={n.sourceUrl}
                        target="_blank"
                        rel="noreferrer"
                        className="mt-1 inline-block text-xs font-semibold text-blue-600 hover:underline"
                      >
                        Official Link ↗
                      </a>
                    </div>
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => {
                        void handleDeleteNotice(n.id);
                      }}
                      className="rounded-lg border border-red-200 px-3 py-1.5 text-xs font-semibold text-red-700 hover:bg-red-50 disabled:opacity-50"
                    >
                      Remove
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {/* EXAM CALENDAR */}
      {activeTab === 'calendar' && (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-5">
          <form
            onSubmit={handlePublishCalendarEvent}
            className="space-y-3 rounded-2xl border border-slate-200 bg-white p-5 lg:col-span-2"
          >
            <h2 className="text-base font-bold text-slate-900">Add Important Exam Date</h2>
            <Field
              label="Event Name *"
              required
              value={eventForm.title}
              onChange={(v) => setEventForm({ ...eventForm, title: v })}
              placeholder="e.g. SSC CGL Tier-1 Exam"
            />
            <div className="grid grid-cols-2 gap-3">
              <Field
                label="Board Code *"
                required
                value={eventForm.authorityCode}
                onChange={(v) => setEventForm({ ...eventForm, authorityCode: v })}
                placeholder="SSC"
              />
              <div>
                <label className="block text-xs font-semibold text-slate-700">Event Type *</label>
                <select
                  value={eventForm.eventType}
                  onChange={(e) => setEventForm({ ...eventForm, eventType: e.target.value })}
                  className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs"
                >
                  {CALENDAR_EVENT_TYPES.map((t) => (
                    <option key={t} value={t}>
                      {t.replace(/_/g, ' ')}
                    </option>
                  ))}
                </select>
              </div>
            </div>
            <Field
              label="Exam Board Name *"
              required
              value={eventForm.authorityName}
              onChange={(v) => setEventForm({ ...eventForm, authorityName: v })}
              placeholder="Staff Selection Commission"
            />
            <div className="grid grid-cols-2 gap-3">
              <Field
                label="Date *"
                type="date"
                required
                value={eventForm.startsAtIso}
                onChange={(v) => setEventForm({ ...eventForm, startsAtIso: v })}
              />
              <Field
                label="End Date (optional)"
                type="date"
                value={eventForm.endsAtIso}
                onChange={(v) => setEventForm({ ...eventForm, endsAtIso: v })}
              />
            </div>
            <Field
              label="Official Link (https://...)"
              value={eventForm.officialUrl}
              onChange={(v) => setEventForm({ ...eventForm, officialUrl: v })}
              placeholder="https://ssc.gov.in/..."
            />
            <label className="flex items-center gap-2 text-xs font-medium text-slate-700">
              <input
                type="checkbox"
                checked={eventForm.isCancelled}
                onChange={(e) => setEventForm({ ...eventForm, isCancelled: e.target.checked })}
              />
              Exam cancelled or postponed
            </label>
            <button
              type="submit"
              disabled={busy}
              className="w-full rounded-xl bg-blue-600 px-4 py-2.5 text-sm font-bold text-white hover:bg-blue-700 disabled:opacity-50"
            >
              {busy ? 'Saving…' : 'Add to Calendar'}
            </button>
          </form>

          <div className="space-y-3 rounded-2xl border border-slate-200 bg-white p-5 lg:col-span-3">
            <h2 className="text-base font-bold text-slate-900">
              Upcoming Exam Dates ({events.length})
            </h2>
            {events.length === 0 ? (
              <p className="rounded-xl border border-dashed border-slate-300 bg-slate-50 p-8 text-center text-sm text-slate-500">
                No exam dates yet. When you auto-fetch an exam with a date, it gets added here
                automatically.
              </p>
            ) : (
              <div className="divide-y divide-slate-100">
                {events.map((ev) => (
                  <div
                    key={ev.id}
                    className="flex flex-wrap items-start justify-between gap-3 py-3.5"
                  >
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="rounded bg-amber-50 px-2 py-0.5 text-[11px] font-bold text-amber-800">
                          {ev.startsAtIso}
                          {ev.endsAtIso ? ` → ${ev.endsAtIso}` : ''}
                        </span>
                        <span className="text-xs text-slate-500">
                          {ev.eventType.replace(/_/g, ' ')}
                        </span>
                      </div>
                      <p className="mt-1 text-sm font-bold text-slate-900">{ev.title}</p>
                      <p className="text-xs text-slate-500">
                        {ev.authorityCode} • {ev.authorityName}
                      </p>
                    </div>
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => {
                        void handleDeleteCalendarEvent(ev.id);
                      }}
                      className="rounded-lg border border-red-200 px-3 py-1.5 text-xs font-semibold text-red-700 hover:bg-red-50 disabled:opacity-50"
                    >
                      Remove
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {/* EXAM BOARDS & SITES */}
      {activeTab === 'authorities' && (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-5">
          <form
            onSubmit={handleSaveAuthority}
            className="space-y-3 rounded-2xl border border-slate-200 bg-white p-5 lg:col-span-2"
          >
            <h2 className="text-base font-bold text-slate-900">Add an Exam Board</h2>
            <div className="grid grid-cols-2 gap-3">
              <Field
                label="Short Code *"
                required
                value={authForm.code}
                onChange={(v) => setAuthForm({ ...authForm, code: v })}
                placeholder="CGPSC"
              />
              <Field
                label="State *"
                required
                value={authForm.stateCode}
                onChange={(v) => setAuthForm({ ...authForm, stateCode: v })}
                placeholder="CG / IN"
              />
            </div>
            <Field
              label="Full Name *"
              required
              value={authForm.name}
              onChange={(v) => setAuthForm({ ...authForm, name: v })}
              placeholder="Chhattisgarh Public Service Commission"
            />
            <div>
              <label className="block text-xs font-semibold text-slate-700">Category *</label>
              <select
                value={authForm.category}
                onChange={(e) => setAuthForm({ ...authForm, category: e.target.value })}
                className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs"
              >
                {AUTHORITY_CATEGORIES.map((c) => (
                  <option key={c} value={c}>
                    {c}
                  </option>
                ))}
              </select>
            </div>
            <Field
              label="Official Website (https://...) *"
              required
              value={authForm.officialWebsiteUrl}
              onChange={(v) => setAuthForm({ ...authForm, officialWebsiteUrl: v })}
              placeholder="https://psc.cg.gov.in"
            />
            <button
              type="submit"
              disabled={busy}
              className="w-full rounded-xl bg-blue-600 px-4 py-2.5 text-sm font-bold text-white hover:bg-blue-700 disabled:opacity-50"
            >
              {busy ? 'Saving…' : 'Save Exam Board'}
            </button>
          </form>

          <div className="rounded-2xl border border-slate-200 bg-white p-5 lg:col-span-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-base font-bold text-slate-900">
                Official Exam Boards ({authorities.length})
              </h2>
              <button
                type="button"
                disabled={busy}
                onClick={() => {
                  void handleSeedAllAuthorities();
                }}
                className="rounded-xl bg-emerald-600 px-4 py-2 text-xs font-bold text-white hover:bg-emerald-700 disabled:opacity-50"
              >
                + Add All 65 Official Boards in One Click
              </button>
            </div>
            {authorities.length === 0 ? (
              <p className="mt-4 rounded-xl border border-dashed border-slate-300 bg-slate-50 p-6 text-center text-sm text-slate-600">
                Click the green button above to add all 65 official Indian exam boards (UPSC, SSC,
                RRB, IBPS, CGPSC, and all State PSCs) automatically.
              </p>
            ) : (
              <div className="mt-4 max-h-96 divide-y divide-slate-100 overflow-y-auto">
                {authorities.map((a) => (
                  <div
                    key={a.code}
                    className="flex items-center justify-between gap-2 py-2.5 text-xs"
                  >
                    <div>
                      <span className="font-bold text-blue-700">{a.code}</span>{' '}
                      <span className="font-medium text-slate-800">{a.name}</span>{' '}
                      <span className="text-slate-400">({a.stateCode})</span>
                    </div>
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => {
                        void handleDeleteAuthority(a.code);
                      }}
                      className="font-semibold text-red-600 hover:underline"
                    >
                      Remove
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
}

export default function AdminControlCenterPage() {
  return (
    <Suspense
      fallback={
        <div className="p-8 text-center text-sm text-slate-500">Loading Admin Dashboard…</div>
      }
    >
      <AdminControlCenterInner />
    </Suspense>
  );
}

function Field({
  label,
  value,
  onChange,
  placeholder,
  type = 'text',
  required = false,
}: {
  label: string;
  value: string;
  onChange: (value: string) => void;
  placeholder?: string;
  type?: string;
  required?: boolean;
}) {
  return (
    <div>
      <label className="block text-xs font-semibold text-slate-700">{label}</label>
      <input
        type={type}
        required={required}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        placeholder={placeholder}
        className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs text-slate-900 outline-none focus:border-blue-600"
      />
    </div>
  );
}

function StatCard({
  label,
  value,
  active,
  accent,
  onClick,
}: {
  label: string;
  value: string;
  active: boolean;
  accent: 'blue' | 'green' | 'amber' | 'slate';
  onClick: () => void;
}) {
  const colors = {
    blue: 'text-blue-700',
    green: 'text-emerald-700',
    amber: 'text-amber-700',
    slate: 'text-slate-900',
  };
  return (
    <button
      type="button"
      onClick={onClick}
      className={`rounded-2xl border p-4 text-left transition ${
        active
          ? 'border-blue-600 bg-blue-50/50 ring-2 ring-blue-100'
          : 'border-slate-200 bg-white hover:border-blue-300'
      }`}
    >
      <p className="text-xs font-semibold text-slate-500">{label}</p>
      <p className={`mt-1 text-2xl font-extrabold ${colors[accent]}`}>{value}</p>
    </button>
  );
}
