'use client';

import { useEffect, useState } from 'react';
import { adminApi, type AdminRecruitmentDto } from '@/lib/admin-api';

export default function RecruitmentsCmsPage() {
  const [items, setItems] = useState<AdminRecruitmentDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);

  const [authorityCode, setAuthorityCode] = useState('SSC');
  const [categorySlug, setCategorySlug] = useState('SSC');
  const [referenceNumber, setReferenceNumber] = useState('');
  const [title, setTitle] = useState('');
  const [stateCodes, setStateCodes] = useState('IN');
  const [vacancyCount, setVacancyCount] = useState('');
  const [closingDateIso, setClosingDateIso] = useState('');
  const [officialNotificationUrl, setOfficialNotificationUrl] = useState('');
  const [officialApplicationUrl, setOfficialApplicationUrl] = useState('');

  async function loadRecruitments() {
    setLoading(true);
    try {
      const data = await adminApi.listRecruitments();
      setItems(data);
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to fetch recruitments.');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    loadRecruitments();
  }, []);

  async function handleCreateDraft(e: React.FormEvent) {
    e.preventDefault();
    setStatusMessage(null);
    setError(null);
    try {
      const created = await adminApi.createRecruitmentDraft({
        authorityCode,
        categorySlug,
        referenceNumber,
        title,
        stateCodes: stateCodes
          .split(',')
          .map((s) => s.trim().toUpperCase())
          .filter(Boolean),
        vacancyCount: vacancyCount ? Number(vacancyCount) : undefined,
        closingDateIso: closingDateIso || undefined,
        officialNotificationUrl: officialNotificationUrl || undefined,
        officialApplicationUrl: officialApplicationUrl || undefined,
      });
      setStatusMessage(
        `Created DRAFT recruitment ${created.referenceNumber}. Move it to PENDING_REVIEW in Verification Queue.`,
      );
      setReferenceNumber('');
      setTitle('');
      await loadRecruitments();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to create recruitment draft.');
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Recruitment Management CMS</h1>
        <p className="mt-1 text-sm text-slate-600">
          New recruitments enter strictly as DRAFT and cannot appear publicly until VERIFIED and PUBLISHED.
        </p>
      </div>

      <form
        onSubmit={handleCreateDraft}
        className="grid grid-cols-1 gap-4 rounded-xl border border-slate-200 bg-white p-5 md:grid-cols-2"
      >
        <h2 className="text-base font-semibold text-slate-900 md:col-span-2">
          Create Recruitment Draft
        </h2>

        <label className="text-xs font-medium text-slate-700">
          Authority Code
          <input
            required
            value={authorityCode}
            onChange={(e) => setAuthorityCode(e.target.value)}
            className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
        </label>

        <label className="text-xs font-medium text-slate-700">
          Category Slug
          <input
            required
            value={categorySlug}
            onChange={(e) => setCategorySlug(e.target.value)}
            className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
        </label>

        <label className="text-xs font-medium text-slate-700">
          Official Reference Number
          <input
            required
            value={referenceNumber}
            onChange={(e) => setReferenceNumber(e.target.value)}
            placeholder="e.g. F.No. HQ-PPII03/2026"
            className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
        </label>

        <label className="text-xs font-medium text-slate-700">
          State Codes (comma-separated)
          <input
            required
            value={stateCodes}
            onChange={(e) => setStateCodes(e.target.value)}
            placeholder="IN or CG,MP"
            className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
        </label>

        <label className="text-xs font-medium text-slate-700 md:col-span-2">
          Official Recruitment Title
          <input
            required
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
        </label>

        <label className="text-xs font-medium text-slate-700">
          Vacancy Count (optional — leave blank if unspecified)
          <input
            type="number"
            min={0}
            value={vacancyCount}
            onChange={(e) => setVacancyCount(e.target.value)}
            className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
        </label>

        <label className="text-xs font-medium text-slate-700">
          Closing Date (ISO YYYY-MM-DD, optional)
          <input
            type="date"
            value={closingDateIso}
            onChange={(e) => setClosingDateIso(e.target.value)}
            className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
        </label>

        <label className="text-xs font-medium text-slate-700">
          Official Notification PDF / URL (HTTPS)
          <input
            type="url"
            value={officialNotificationUrl}
            onChange={(e) => setOfficialNotificationUrl(e.target.value)}
            placeholder="https://..."
            className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
        </label>

        <label className="text-xs font-medium text-slate-700">
          Official Application Portal URL (HTTPS)
          <input
            type="url"
            value={officialApplicationUrl}
            onChange={(e) => setOfficialApplicationUrl(e.target.value)}
            placeholder="https://..."
            className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
        </label>

        <div className="md:col-span-2">
          <button
            type="submit"
            className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-700"
          >
            Save as DRAFT
          </button>
        </div>
      </form>

      {statusMessage && (
        <div className="rounded-lg border border-emerald-200 bg-emerald-50 p-3 text-sm text-emerald-900">
          {statusMessage}
        </div>
      )}
      {error && (
        <div className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800">
          {error}
        </div>
      )}

      <section className="rounded-xl border border-slate-200 bg-white p-5">
        <h2 className="text-base font-semibold text-slate-900">All Recruitments ({items.length})</h2>
        {loading ? (
          <p className="mt-3 text-sm text-slate-500">Loading recruitments…</p>
        ) : items.length === 0 ? (
          <p className="mt-3 text-sm text-slate-500">No recruitment records in database yet.</p>
        ) : (
          <div className="mt-3 overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 text-xs uppercase text-slate-500">
                <tr>
                  <th className="py-2 pr-4">Authority</th>
                  <th className="py-2 pr-4">Reference</th>
                  <th className="py-2 pr-4">Title</th>
                  <th className="py-2 pr-4">State</th>
                  <th className="py-2">Rev</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {items.map((item) => (
                  <tr key={item.id}>
                    <td className="py-2.5 pr-4 font-semibold text-blue-700">{item.authority.code}</td>
                    <td className="py-2.5 pr-4 font-mono text-xs">{item.referenceNumber}</td>
                    <td className="py-2.5 pr-4">{item.title}</td>
                    <td className="py-2.5 pr-4">
                      <span className="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs font-medium">
                        {item.verificationState}
                      </span>
                    </td>
                    <td className="py-2.5">v{item.revisionNumber}</td>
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
