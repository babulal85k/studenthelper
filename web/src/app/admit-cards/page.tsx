import type { Metadata } from 'next';
import { publicApi } from '@/lib/public-api';

export const dynamic = 'force-dynamic';

export const metadata: Metadata = {
  title: 'Official Admit Cards | ExamSaathi',
  description:
    'Verified government exam admit card releases with direct links to official Central and State recruitment portals.',
};

export default async function AdmitCardsPage() {
  const { data, error } = await publicApi.listAdmitCards();
  const items = data?.items ?? [];

  return (
    <div className="space-y-6">
      <header className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
        <h1 className="text-2xl font-bold text-slate-900">Verified Admit Card Releases</h1>
        <p className="mt-1 text-sm text-slate-600">
          Download call letters and hall tickets exclusively from the official recruiting authority
          website linked below.
        </p>
      </header>

      {error && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-xs text-amber-900">
          Unable to load live admit cards right now ({error}).
        </div>
      )}

      {items.length === 0 ? (
        <div className="rounded-2xl border border-dashed border-slate-300 bg-white p-8 text-center">
          <p className="font-semibold text-slate-800">No verified admit cards currently listed</p>
          <p className="mt-1 text-sm text-slate-600">
            Admit card links are published only after Verification Officer review.
          </p>
        </div>
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {items.map((item) => (
            <article key={item.id} className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
              <div className="flex items-center justify-between text-xs">
                <span className="font-bold text-blue-700">{item.authorityName}</span>
                <span className="rounded-full bg-emerald-50 px-2.5 py-0.5 font-semibold text-emerald-700">
                  {item.verificationStatus}
                </span>
              </div>
              <h2 className="mt-2 font-bold text-slate-900">{item.title}</h2>
              <p className="mt-1 text-sm text-slate-600">{item.summary}</p>
              <p className="mt-2 text-xs text-slate-500">
                Published: {item.publishedAtIso.slice(0, 10)} · Retrieved:{' '}
                {item.retrievedAtIso.slice(0, 10)} · Rev {item.revisionNumber}
              </p>
              <a
                href={item.officialUrl}
                target="_blank"
                rel="noreferrer"
                className="mt-3 inline-block rounded-xl bg-blue-700 px-3.5 py-2 text-xs font-semibold text-white hover:bg-blue-800"
              >
                Open Official Admit Card Portal ↗
              </a>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}
