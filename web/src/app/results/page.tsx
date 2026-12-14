import type { Metadata } from 'next';
import { publicApi } from '@/lib/public-api';

export const dynamic = 'force-dynamic';

export const metadata: Metadata = {
  title: 'Verified Exam Results, Merit Lists & Cutoffs | ExamSaathi',
  description:
    'Official government examination results, merit lists, and category-wise cutoff scores across Central and State authorities.',
};

export default async function ResultsPage() {
  const [resultsRes, cutoffsRes] = await Promise.all([
    publicApi.listResults(),
    publicApi.listCutoffs(),
  ]);

  const results = resultsRes.data?.items ?? [];
  const cutoffs = cutoffsRes.data ?? [];

  return (
    <div className="space-y-8">
      <header className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
        <h1 className="text-2xl font-bold text-slate-900">Results, Merit Lists &amp; Cutoffs</h1>
        <p className="mt-1 text-sm text-slate-600">
          Verified examination results and official category-wise cutoff records linked directly to
          publishing government authorities.
        </p>
      </header>

      {(resultsRes.error || cutoffsRes.error) && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-xs text-amber-900">
          Live API sync notice: {resultsRes.error ?? cutoffsRes.error}.
        </div>
      )}

      <section className="space-y-3">
        <h2 className="text-lg font-bold text-slate-900">Verified Results ({results.length})</h2>
        {results.length === 0 ? (
          <div className="rounded-2xl border border-dashed border-slate-300 bg-white p-6 text-center text-sm text-slate-600">
            No verified examination results published yet.
          </div>
        ) : (
          <div className="grid gap-4 md:grid-cols-2">
            {results.map((r) => (
              <article key={r.id} className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-bold text-blue-700">
                    {r.authorityCode} · {r.authorityName}
                  </span>
                  <span className="rounded-full bg-emerald-50 px-2.5 py-0.5 font-semibold text-emerald-700">
                    {r.verificationStatus}
                  </span>
                </div>
                <h3 className="mt-2 font-bold text-slate-900">{r.title}</h3>
                <p className="mt-1 text-xs text-slate-500">
                  {r.recruitmentTitle} · Published {r.publishedAtIso.slice(0, 10)}
                </p>
                <a
                  href={r.officialUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="mt-3 inline-block text-xs font-semibold text-blue-700 hover:underline"
                >
                  Open Official Result PDF / Portal ↗
                </a>
              </article>
            ))}
          </div>
        )}
      </section>

      <section className="space-y-3">
        <h2 className="text-lg font-bold text-slate-900">Official Cutoffs ({cutoffs.length})</h2>
        {cutoffs.length === 0 ? (
          <div className="rounded-2xl border border-dashed border-slate-300 bg-white p-6 text-center text-sm text-slate-600">
            No official cutoff tables published yet.
          </div>
        ) : (
          <div className="overflow-x-auto rounded-2xl border border-slate-200 bg-white shadow-sm">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-600">
                <tr>
                  <th className="px-4 py-3">Authority</th>
                  <th className="px-4 py-3">Recruitment</th>
                  <th className="px-4 py-3">Stage</th>
                  <th className="px-4 py-3">Category</th>
                  <th className="px-4 py-3">Cutoff</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {cutoffs.map((c) => (
                  <tr key={c.id}>
                    <td className="px-4 py-3 font-semibold text-blue-700">{c.authorityCode}</td>
                    <td className="px-4 py-3">{c.recruitmentTitle}</td>
                    <td className="px-4 py-3">{c.stageName}</td>
                    <td className="px-4 py-3">{c.categoryCode}</td>
                    <td className="px-4 py-3 font-semibold">
                      {c.cutoffScore}
                      {c.maxScore ? ` / ${c.maxScore}` : ''}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}
