import type { Metadata } from 'next';
import { publicApi } from '@/lib/public-api';

export const dynamic = 'force-dynamic';

export const metadata: Metadata = {
  title: 'Government Exam Calendar | ExamSaathi',
  description:
    'Track verified application opening dates, closing deadlines, examination schedules, admit cards, and result timelines across India.',
};

export default async function ExamCalendarPage() {
  const { data, error } = await publicApi.listCalendarEvents();
  const items = data?.items ?? [];

  return (
    <div className="space-y-6">
      <header className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
        <h1 className="text-2xl font-bold text-slate-900">Exam Calendar &amp; Deadlines</h1>
        <p className="mt-1 text-sm text-slate-600">
          Verified application opening, closing, exam date, admit card, and result milestones synced
          to the latest official recruitment revision. Use the Android app for local WorkManager
          deadline alerts.
        </p>
      </header>

      {error && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-xs text-amber-900">
          Live calendar API notice: {error}.
        </div>
      )}

      {items.length === 0 ? (
        <div className="rounded-2xl border border-dashed border-slate-300 bg-white p-8 text-center">
          <p className="font-semibold text-slate-800">No upcoming verified exam events scheduled yet</p>
          <p className="mt-1 text-sm text-slate-600">
            Verified exam milestones will appear automatically when published in the Admin Console.
          </p>
        </div>
      ) : (
        <div className="space-y-3">
          {items.map((ev) => (
            <article
              key={ev.id}
              className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm"
            >
              <div>
                <div className="flex flex-wrap items-center gap-2 text-xs">
                  <span className="font-bold text-blue-700">{ev.authorityCode}</span>
                  <span className="rounded-full bg-slate-100 px-2.5 py-0.5 font-semibold text-slate-700">
                    {ev.eventType.replace('_', ' ')}
                  </span>
                  <span className="text-slate-500">Rev {ev.revisionNumber}</span>
                </div>
                <h2 className="mt-1 font-bold text-slate-900">{ev.title}</h2>
                <p className="text-xs text-slate-600">{ev.recruitmentTitle}</p>
              </div>
              <div className="text-right">
                <p className="text-sm font-bold text-slate-900">{ev.startsAtIso.slice(0, 10)}</p>
                {ev.officialUrl && (
                  <a
                    href={ev.officialUrl}
                    target="_blank"
                    rel="noreferrer"
                    className="mt-1 inline-block text-xs font-semibold text-blue-700 hover:underline"
                  >
                    Official Notice ↗
                  </a>
                )}
              </div>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}
