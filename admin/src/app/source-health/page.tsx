'use client';

import { useEffect, useState } from 'react';
import { adminApi, type SourceHealthSummaryDto } from '@/lib/admin-api';

export default function SourceHealthMonitoringPage() {
  const [summary, setSummary] = useState<SourceHealthSummaryDto | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    adminApi
      .getSourceHealth()
      .then((data) => {
        setSummary(data);
        setError(null);
      })
      .catch((err: unknown) => {
        setError(err instanceof Error ? err.message : 'Unable to load source health telemetry.');
      });
  }, []);

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Source Health Monitoring</h1>
        <p className="mt-1 text-sm text-slate-600">
          Real-time collector health, run logs, HTTP status diagnostics, and unresolved operational alerts.
        </p>
      </div>

      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      {summary && (
        <>
          <div className="grid grid-cols-2 gap-4 sm:grid-cols-3 lg:grid-cols-6">
            <Stat label="Total" value={String(summary.totalSources)} />
            <Stat label="Active" value={String(summary.activeSources)} />
            <Stat label="Healthy" value={String(summary.healthySources)} />
            <Stat label="Degraded" value={String(summary.degradedSources)} />
            <Stat label="Failing" value={String(summary.failingSources)} />
            <Stat
              label="Success Rate"
              value={summary.collectionSuccessRate !== null ? `${summary.collectionSuccessRate}%` : '—'}
            />
          </div>

          <section className="rounded-xl border border-slate-200 bg-white p-5">
            <h2 className="text-base font-semibold text-slate-900">Unresolved Admin Alerts</h2>
            {summary.unresolvedAlerts.length === 0 ? (
              <p className="mt-2 text-sm text-slate-500">No unresolved collector or pipeline alerts.</p>
            ) : (
              <ul className="mt-3 divide-y divide-slate-100 text-sm">
                {summary.unresolvedAlerts.map((alert) => (
                  <li key={alert.id} className="py-2.5">
                    <span className="font-semibold text-red-700">[{alert.severity}] {alert.category}:</span>{' '}
                    <span className="text-slate-700">{alert.message}</span>
                  </li>
                ))}
              </ul>
            )}
          </section>

          <section className="rounded-xl border border-slate-200 bg-white p-5">
            <h2 className="text-base font-semibold text-slate-900">Recent Collector Runs</h2>
            {summary.recentRuns.length === 0 ? (
              <p className="mt-2 text-sm text-slate-500">No collector runs recorded yet.</p>
            ) : (
              <div className="mt-3 overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="border-b border-slate-200 text-slate-500">
                    <tr>
                      <th className="py-2 pr-3">Source</th>
                      <th className="py-2 pr-3">Status</th>
                      <th className="py-2 pr-3">Fetched</th>
                      <th className="py-2 pr-3">New</th>
                      <th className="py-2 pr-3">Duration</th>
                      <th className="py-2">Started</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {summary.recentRuns.map((run) => (
                      <tr key={run.id}>
                        <td className="py-2 pr-3 font-medium text-slate-800">
                          {run.source?.authority.code ?? run.sourceId.slice(0, 8)} —{' '}
                          {run.source?.sourceName ?? 'Source'}
                        </td>
                        <td className="py-2 pr-3 font-semibold">{run.status}</td>
                        <td className="py-2 pr-3">{run.itemsFetched}</td>
                        <td className="py-2 pr-3">{run.newItemsCount}</td>
                        <td className="py-2 pr-3">{run.durationMs != null ? `${run.durationMs}ms` : '—'}</td>
                        <td className="py-2 text-slate-500">
                          {new Date(run.startedAt).toLocaleString()}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </>
      )}
    </div>
  );
}

function Stat({ label, value }: { label: string; value: string }) {
  return (
    <div className="rounded-xl border border-slate-200 bg-white p-4">
      <p className="text-[11px] font-medium uppercase tracking-wide text-slate-500">{label}</p>
      <p className="mt-1 text-2xl font-bold text-slate-900">{value}</p>
    </div>
  );
}
