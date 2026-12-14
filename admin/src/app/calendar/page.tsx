'use client';

import { useEffect, useState } from 'react';
import { adminApi, type AdminRecruitmentDto } from '@/lib/admin-api';

type CalendarEventItem = Awaited<ReturnType<typeof adminApi.listCalendarEvents>>['items'][number];

const EVENT_TYPES = [
  'EXAM_DATE',
  'EXAM_POSTPONEMENT',
  'COUNSELLING',
  'DOCUMENT_VERIFICATION',
  'ADMIT_CARD',
  'RESULT',
  'APPLICATION_DEADLINE',
];

export default function ExamCalendarManagementPage() {
  const [events, setEvents] = useState<CalendarEventItem[]>([]);
  const [recruitments, setRecruitments] = useState<AdminRecruitmentDto[]>([]);
  const [recruitmentId, setRecruitmentId] = useState('');
  const [eventType, setEventType] = useState('EXAM_DATE');
  const [title, setTitle] = useState('');
  const [startsAt, setStartsAt] = useState('');
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    try {
      const [ev, recs] = await Promise.all([
        adminApi.listCalendarEvents(),
        adminApi.listRecruitments(),
      ]);
      setEvents(ev.items);
      setRecruitments(recs);
      if (!recruitmentId && recs.length > 0) setRecruitmentId(recs[0].id);
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load exam calendar.');
    }
  }

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault();
    setNotice(null);
    setError(null);
    try {
      await adminApi.createCalendarEvent({
        recruitmentId,
        eventType,
        title,
        startsAtIso: new Date(startsAt).toISOString(),
      });
      setTitle('');
      setStartsAt('');
      setNotice('Calendar event created.');
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to create calendar event.');
    }
  }

  async function handlePostpone(id: string) {
    try {
      await adminApi.updateCalendarEvent(id, { eventType: 'EXAM_POSTPONEMENT' });
      setNotice('Event flagged as EXAM_POSTPONEMENT with revision audit log.');
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to update event.');
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Exam Calendar, Counselling & Document Verification</h1>
        <p className="mt-1 text-sm text-slate-600">
          Manage official examination schedules, postponements, counselling dates, and document verification timetables.
        </p>
      </div>

      {notice && <p className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-900">{notice}</p>}
      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      <form onSubmit={handleCreate} className="space-y-3 rounded-xl border border-slate-200 bg-white p-4">
        <h2 className="text-sm font-semibold text-slate-900">Add Schedule / Counselling / DV Event</h2>
        <div className="grid gap-3 md:grid-cols-2">
          <select
            value={recruitmentId}
            onChange={(e) => setRecruitmentId(e.target.value)}
            required
            className="rounded-lg border border-slate-300 px-3 py-2 text-xs"
          >
            <option value="">Select linked recruitment…</option>
            {recruitments.map((r) => (
              <option key={r.id} value={r.id}>
                {r.authority.code} — {r.title}
              </option>
            ))}
          </select>
          <select
            value={eventType}
            onChange={(e) => setEventType(e.target.value)}
            className="rounded-lg border border-slate-300 px-3 py-2 text-xs"
          >
            {EVENT_TYPES.map((t) => (
              <option key={t} value={t}>
                {t}
              </option>
            ))}
          </select>
          <input
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            required
            placeholder="Event Title (e.g. Document Verification Round 1)"
            className="rounded-lg border border-slate-300 px-3 py-2 text-xs"
          />
          <input
            value={startsAt}
            onChange={(e) => setStartsAt(e.target.value)}
            required
            type="datetime-local"
            className="rounded-lg border border-slate-300 px-3 py-2 text-xs"
          />
        </div>
        <button
          type="submit"
          className="rounded-lg bg-blue-700 px-4 py-2 text-xs font-semibold text-white hover:bg-blue-800"
        >
          Add Calendar Event
        </button>
      </form>

      <div className="space-y-3">
        {events.map((ev) => (
          <div
            key={ev.id}
            className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white p-4"
          >
            <div>
              <span className="rounded bg-blue-50 px-2 py-0.5 text-[11px] font-semibold text-blue-700">
                {ev.authorityCode} · {ev.eventType}
                {ev.isCancelled ? ' · CANCELLED' : ''}
              </span>
              <p className="mt-1 font-semibold text-slate-900">{ev.title}</p>
              <p className="text-xs text-slate-600">
                {new Date(ev.startsAtIso).toLocaleString()} · {ev.recruitmentTitle}
              </p>
            </div>
            {ev.eventType !== 'EXAM_POSTPONEMENT' && (
              <button
                type="button"
                onClick={() => handlePostpone(ev.id)}
                className="rounded-lg border border-amber-300 px-3 py-1.5 text-xs font-semibold text-amber-800"
              >
                Mark Postponed
              </button>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}
