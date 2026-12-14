import type { Metadata } from 'next';
import { publicApi } from '@/lib/public-api';

export const dynamic = 'force-dynamic';

export const metadata: Metadata = {
  title: 'Official Answer Keys | ExamSaathi',
  description: 'Verified provisional and final government examination answer keys with official links.',
};

export default async function AnswerKeysPage() {
  const { data, error } = await publicApi.listAnswerKeys();
  const items = data?.items ?? [];

  return (
    <div className="space-y-6">
      <header className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
        <h1 className="text-2xl font-bold text-slate-900">Verified Answer Keys</h1>
        <p className="mt-1 text-sm text-slate-600">
          Check provisional and final answer keys and objection windows directly on official
          recruitment portals.
        </p>
      </header>

      {error && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-xs text-amber-900">
          Unable to reach live answer keys API ({error}).
        </div>
      )}

      {items.length === 0 ? (
        <div className="rounded-2xl border border-dashed border-slate-300 bg-white p-8 text-center">
          <p className="font-semibold text-slate-800">No verified answer keys published yet</p>
          <p className="mt-1 text-sm text-slate-600">
            Official answer key links appear here as soon as verified by our team.
          </p>
        </div>
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {items.map((item) => (
            <article key={item.id} className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
              <div className="flex items-center justify-between text-xs">
                <span className="font-bold text-blue-700">{item.authorityCode}</span>
                <span className="rounded-full bg-emerald-50 px-2.5 py-0.5 font-semibold text-emerald-700">
                  {item.verificationStatus}
                </span>
              </div>
              <h2 className="mt-2 font-bold text-slate-900">{item.title}</h2>
              <p className="mt-1 text-xs text-slate-500">
                {item.recruitmentTitle} · Published {item.publishedAtIso.slice(0, 10)}
              </p>
              <a
                href={item.officialUrl}
                target="_blank"
                rel="noreferrer"
                className="mt-3 inline-block text-xs font-semibold text-blue-700 hover:underline"
              >
                Open Official Answer Key ↗
              </a>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}
