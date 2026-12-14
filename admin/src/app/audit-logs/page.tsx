'use client';

import { useEffect, useState } from 'react';
import { adminApi, type AdminAuditLogDto } from '@/lib/admin-api';

export default function AuditLogsPage() {
  const [logs, setLogs] = useState<AdminAuditLogDto[]>([]);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    adminApi
      .listAuditLogs(100)
      .then((data) => {
        setLogs(data);
        setError(null);
      })
      .catch((err: unknown) => {
        setError(err instanceof Error ? err.message : 'Unable to fetch audit logs.');
      });
  }, []);

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Administrative Audit Logs</h1>
        <p className="mt-1 text-sm text-slate-600">
          Immutable record of verification transitions, CMS edits, and configuration updates.
        </p>
      </div>

      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white p-5">
        {logs.length === 0 ? (
          <p className="text-sm text-slate-500">No audit entries available.</p>
        ) : (
          <table className="w-full text-left text-sm">
            <thead className="border-b border-slate-200 text-xs uppercase text-slate-500">
              <tr>
                <th className="py-2 pr-4">Timestamp (UTC)</th>
                <th className="py-2 pr-4">Admin</th>
                <th className="py-2 pr-4">Action</th>
                <th className="py-2">Entity</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {logs.map((log) => (
                <tr key={log.id}>
                  <td className="py-2 pr-4 font-mono text-xs">{log.createdAt}</td>
                  <td className="py-2 pr-4">{log.admin.displayName} ({log.admin.email})</td>
                  <td className="py-2 pr-4 font-semibold text-blue-700">{log.action}</td>
                  <td className="py-2 font-mono text-xs">{log.entityType}:{log.entityId}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  );
}
