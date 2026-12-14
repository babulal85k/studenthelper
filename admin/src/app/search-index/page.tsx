'use client';

import { useEffect, useState } from 'react';
import { adminApi } from '@/lib/admin-api';

type IndexStatus = Awaited<ReturnType<typeof adminApi.getSearchIndexStatus>>;

export default function SearchIndexManagementPage() {
  const [status, setStatus] = useState<IndexStatus | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function load() {
    try {
      setStatus(await adminApi.getSearchIndexStatus());
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load search index status.');
    }
  }

  useEffect(() => {
    load();
  }, []);

  async function handleReindex() {
    setBusy(true);
    setNotice(null);
    setError(null);
    try {
      const res = await adminApi.triggerSearchReindex();
      setNotice(
        `Reindex finished: ${res.indexedRecruitments} verified recruitments and ${res.indexedNews} verified news articles processed (Typesense configured=${String(res.configured)}).`,
      );
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Reindex failed.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Search Index & Feed Cache Management</h1>
          <p className="mt-1 text-sm text-slate-600">
            Monitor Typesense collections, verify PostgreSQL-to-Typesense parity, and trigger manual full re-indexing.
          </p>
        </div>
        <button
          type="button"
          disabled={busy}
          onClick={handleReindex}
          className="rounded-lg bg-blue-700 px-4 py-2 text-xs font-semibold text-white hover:bg-blue-800 disabled:opacity-50"
        >
          {busy ? 'Reindexing…' : 'Reindex All Verified Content'}
        </button>
      </div>

      {notice && <p className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-900">{notice}</p>}
      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      {status && (
        <div className="grid gap-4 sm:grid-cols-3">
          <div className="rounded-xl border border-slate-200 bg-white p-4">
            <p className="text-xs font-medium text-slate-500">Typesense Status</p>
            <p className="mt-1 text-xl font-bold text-slate-900">{status.status}</p>
          </div>
          <div className="rounded-xl border border-slate-200 bg-white p-4">
            <p className="text-xs font-medium text-slate-500">DB Verified Recruitments</p>
            <p className="mt-1 text-xl font-bold text-blue-700">{status.dbVerifiedRecruitments}</p>
          </div>
          <div className="rounded-xl border border-slate-200 bg-white p-4">
            <p className="text-xs font-medium text-slate-500">DB Verified News</p>
            <p className="mt-1 text-xl font-bold text-emerald-700">{status.dbVerifiedNews}</p>
          </div>
        </div>
      )}

      {status && (
        <div className="rounded-xl border border-slate-200 bg-white p-4">
          <h2 className="text-sm font-semibold text-slate-900">Feed Cache Invalidation Versions</h2>
          <div className="mt-3 grid gap-2 sm:grid-cols-5">
            {Object.entries(status.feedCacheVersions).map(([scope, version]) => (
              <div key={scope} className="rounded-lg border border-slate-200 p-3 text-xs">
                <p className="uppercase text-slate-500">{scope}</p>
                <p className="mt-1 text-base font-bold text-slate-900">v{version}</p>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
