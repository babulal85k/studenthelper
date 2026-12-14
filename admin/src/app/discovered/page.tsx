'use client';

import { useEffect, useState } from 'react';
import { adminApi } from '@/lib/admin-api';

type DiscoveredRow = Awaited<ReturnType<typeof adminApi.listDiscoveredNotices>>[number];

export default function DiscoveredNoticesPage() {
  const [items, setItems] = useState<DiscoveredRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    setLoading(true);
    try {
      setItems(await adminApi.listDiscoveredNotices(100));
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load discovered notices.');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    load();
  }, []);

  async function handlePublishNews(rawId: string) {
    setNotice(null);
    setError(null);
    try {
      const res = await adminApi.publishDiscoveredToNews(rawId);
      setNotice(`Published attributed news article '${res.title}' (${res.verificationState}).`);
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to publish news article.');
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Newly Discovered Notices</h1>
        <p className="mt-1 text-sm text-slate-600">
          Raw notices fetched by official source collectors. Every item below is clearly marked DISCOVERED (Unverified) until extracted and approved by a human verifier.
        </p>
      </div>

      {notice && <p className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-900">{notice}</p>}
      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      {loading ? (
        <p className="text-sm text-slate-500">Loading discovered notices…</p>
      ) : items.length === 0 ? (
        <div className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-600">
          No newly discovered notices recorded yet. Run a registered collector from Source Registry.
        </div>
      ) : (
        <div className="space-y-3">
          {items.map((item) => (
            <article
              key={item.id}
              className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-slate-200 bg-white p-4"
            >
              <div className="min-w-0 flex-1 space-y-1">
                <div className="flex flex-wrap items-center gap-2 text-[11px] font-semibold">
                  <span className="rounded bg-blue-50 px-2 py-0.5 text-blue-700">
                    {item.source.authority.code}
                  </span>
                  <span className="rounded bg-amber-100 px-2 py-0.5 text-amber-900">
                    {item.verificationState} (Unverified)
                  </span>
                  <span className="text-slate-500">{item.stateCode} · {item.categorySlug}</span>
                </div>
                <p className="font-semibold text-slate-900">{item.headline}</p>
                {item.shortSummary && <p className="text-xs text-slate-600">{item.shortSummary}</p>}
                <p className="text-[11px] text-slate-500">
                  Source: {item.source.sourceName} ({item.publisher}) · Retrieved:{' '}
                  {new Date(item.retrievedAt).toLocaleString()}
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <a
                  href={item.originalUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="rounded-lg border border-blue-200 bg-blue-50 px-3 py-1.5 text-xs font-semibold text-blue-700 hover:bg-blue-100"
                >
                  Open Official Notice
                </a>
                {item.verificationState !== 'PUBLISHED' && (
                  <button
                    type="button"
                    onClick={() => handlePublishNews(item.id)}
                    className="rounded-lg bg-emerald-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-emerald-700"
                  >
                    Approve & Publish News
                  </button>
                )}
              </div>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}
