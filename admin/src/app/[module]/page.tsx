'use client';

import { useParams } from 'next/navigation';
import { useEffect, useState } from 'react';
import { adminApi } from '@/lib/admin-api';
import { ADMIN_NAV_MODULES } from '@/lib/rbac';

export default function AdminModulePage() {
  const params = useParams<{ module: string }>();
  const slug = params?.module ?? '';
  const mod = ADMIN_NAV_MODULES.find((m) => m.slug === slug);

  const [rows, setRows] = useState<Array<Record<string, unknown>>>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);

    const loader: Promise<unknown[]> = (() => {
      switch (slug) {
        case 'states':
          return adminApi.listStates();
        case 'users':
          return adminApi.listUsers();
        case 'support':
          return adminApi.listSupportTickets();
        case 'advertising':
          return adminApi.listAdSettings();
        case 'settings':
          return adminApi.listFeatureFlags();
        case 'notices':
        case 'admit-cards':
        case 'results':
        case 'calendar':
          return adminApi.listNews();
        default:
          return Promise.resolve([]);
      }
    })();

    loader
      .then((data) => {
        if (active) setRows(data as Array<Record<string, unknown>>);
      })
      .catch((err: unknown) => {
        if (active) setError(err instanceof Error ? err.message : 'Unable to load module data.');
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, [slug]);

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">{mod?.label ?? slug}</h1>
        <p className="mt-1 text-sm text-slate-600">
          {mod ? `Module group: ${mod.group}` : 'Admin console section'} • Server-side RBAC enforced.
        </p>
      </div>

      {error && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900">
          {error}
        </div>
      )}

      {loading ? (
        <p className="text-sm text-slate-500">Loading records…</p>
      ) : rows.length === 0 ? (
        <div className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-600">
          No records found for this module yet.
        </div>
      ) : (
        <div className="space-y-2">
          {rows.map((row, idx) => (
            <pre
              key={String(row.id ?? row.code ?? row.key ?? row.placementKey ?? idx)}
              className="overflow-x-auto rounded-lg border border-slate-200 bg-white p-3 text-xs text-slate-800"
            >
              {JSON.stringify(row, null, 2)}
            </pre>
          ))}
        </div>
      )}
    </div>
  );
}
