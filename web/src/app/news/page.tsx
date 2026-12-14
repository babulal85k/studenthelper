import type { Metadata } from 'next';
import Link from 'next/link';
import { publicApi } from '@/lib/public-api';

export const dynamic = 'force-dynamic';

export const metadata: Metadata = {
  title: 'Verified Government Exam News & Notices | ExamSaathi',
  description:
    'Verified vacancy news, exam schedules, document verification notices, cancellations, government schemes, and current affairs with official authority links.',
};

const MODULES = [
  { slug: '', label: 'All Verified' },
  { slug: 'vacancy_news', label: 'Vacancy News' },
  { slug: 'announcement', label: 'Announcements' },
  { slug: 'exam_schedule', label: 'Exam Schedules' },
  { slug: 'admit_card', label: 'Admit Cards' },
  { slug: 'answer_key', label: 'Answer Keys' },
  { slug: 'result', label: 'Results' },
  { slug: 'cutoff', label: 'Cutoffs' },
  { slug: 'merit_list', label: 'Merit Lists' },
  { slug: 'document_verification', label: 'Doc Verification' },
  { slug: 'cancellation', label: 'Cancellations' },
  { slug: 'govt_scheme', label: 'Govt Schemes' },
  { slug: 'current_affairs', label: 'Current Affairs' },
];

export default async function NewsPage({
  searchParams,
}: {
  searchParams: Promise<{ type?: string; state?: string; q?: string }>;
}) {
  const sp = await searchParams;
  const { data, error } = await publicApi.listNews({
    type: sp.type,
    state: sp.state,
    q: sp.q,
  });

  const items = data?.items ?? [];

  return (
    <div className="space-y-6">
      <header className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
        <h1 className="text-2xl font-bold text-slate-900">Verified Government News &amp; Notices</h1>
        <p className="mt-1 text-sm text-slate-600">
          Every notice preserves its publishing authority, official source URL, publication date,
          retrieval date, verification status, and revision number.
        </p>

        <div className="mt-4 flex flex-wrap gap-2">
          {MODULES.map((mod) => {
            const active = (sp.type ?? '') === mod.slug;
            return (
              <Link
                key={mod.slug || 'all'}
                href={mod.slug ? `/news?type=${mod.slug}` : '/news'}
                className={`rounded-full px-3 py-1 text-xs font-semibold ${
                  active
                    ? 'bg-blue-700 text-white'
                    : 'border border-slate-200 bg-slate-50 text-slate-700 hover:border-blue-300'
                }`}
              >
                {mod.label}
              </Link>
            );
          })}
        </div>
      </header>

      {error && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-xs text-amber-900">
          Live API sync note: {error}. Showing verified records once backend is reachable.
        </div>
      )}

      {items.length === 0 ? (
        <div className="rounded-2xl border border-dashed border-slate-300 bg-white p-8 text-center">
          <p className="font-semibold text-slate-800">No verified notices published in this category yet</p>
          <p className="mt-1 text-sm text-slate-600">
            ExamSaathi never invents or auto-publishes unverified government notices.
          </p>
        </div>
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {items.map((notice) => (
            <article key={notice.id} className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
              <div className="flex items-center justify-between gap-2 text-xs">
                <span className="font-bold text-blue-700">
                  {notice.type.replace('_', ' ')} · {notice.authorityName}
                </span>
                <span className="rounded-full bg-emerald-50 px-2.5 py-0.5 font-semibold text-emerald-700">
                  {notice.verificationStatus}
                </span>
              </div>
              <h2 className="mt-2 font-bold text-slate-900">{notice.title}</h2>
              <p className="mt-1 text-sm text-slate-600">{notice.summary}</p>
              <p className="mt-3 text-xs text-slate-500">
                Published: {notice.publishedAtIso.slice(0, 10)} · Retrieved:{' '}
                {notice.retrievedAtIso.slice(0, 10)} · Rev {notice.revisionNumber}
              </p>
              <a
                href={notice.sourceUrl}
                target="_blank"
                rel="noreferrer"
                className="mt-3 inline-block text-xs font-semibold text-blue-700 hover:underline"
              >
                Open Official Source Website ↗
              </a>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}
