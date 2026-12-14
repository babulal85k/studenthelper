'use client';

import { useEffect, useState } from 'react';
import { adminApi } from '@/lib/admin-api';

type DispatchRow = Awaited<ReturnType<typeof adminApi.listNotificationDispatches>>[number];

export default function NotificationsManagementPage() {
  const [dispatches, setDispatches] = useState<DispatchRow[]>([]);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    try {
      setDispatches(await adminApi.listNotificationDispatches(50));
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load notification dispatches.');
    }
  }

  useEffect(() => {
    load();
  }, []);

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Personalized FCM Notification Dispatches</h1>
        <p className="mt-1 text-sm text-slate-600">
          Audit deduplicated push notification dispatches filtered by user state, authority, exam interests, and alert preferences.
        </p>
      </div>

      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      <div className="space-y-3">
        {dispatches.length === 0 ? (
          <div className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-600">
            No FCM notification dispatches recorded yet.
          </div>
        ) : (
          dispatches.map((d) => (
            <div
              key={d.id}
              className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-slate-200 bg-white p-4"
            >
              <div className="space-y-1">
                <div className="flex flex-wrap items-center gap-2 text-[11px] font-semibold">
                  <span className="rounded bg-blue-50 px-2 py-0.5 text-blue-700">{d.eventType}</span>
                  <span className="rounded bg-slate-100 px-2 py-0.5 text-slate-800">{d.status}</span>
                </div>
                <p className="font-mono text-xs text-slate-800">{d.dedupeKey}</p>
                <p className="text-xs text-slate-600">
                  Matched Users: {d.targetUserCount} · Delivered: {d.successCount} · Failed: {d.failureCount}
                </p>
                {d.errorMessage && <p className="text-xs text-amber-800">{d.errorMessage}</p>}
              </div>
              <span className="text-xs text-slate-500">
                {new Date(d.dispatchedAt).toLocaleString()}
              </span>
            </div>
          ))
        )}
      </div>
    </div>
  );
}
