'use client';

import { useEffect, useState } from 'react';
import { adminApi } from '@/lib/admin-api';

type AdmitCardItem = Awaited<ReturnType<typeof adminApi.listAdminAdmitCards>>['items'][number];

export default function AdmitCardsManagementPage() {
  const [items, setItems] = useState<AdmitCardItem[]>([]);
  const [title, setTitle] = useState('');
  const [summary, setSummary] = useState('');
  const [authorityName, setAuthorityName] = useState('');
  const [officialUrl, setOfficialUrl] = useState('');
  const [stateCode, setStateCode] = useState('IN');
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    try {
      const res = await adminApi.listAdminAdmitCards();
      setItems(res.items);
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load admit cards.');
    }
  }

  useEffect(() => {
    load();
  }, []);

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault();
    setNotice(null);
    setError(null);
    try {
      await adminApi.createAdmitCardDraft({
        title,
        summary,
        authorityName,
        officialUrl,
        stateCode,
      });
      setTitle('');
      setSummary('');
      setAuthorityName('');
      setOfficialUrl('');
      setNotice('Admit card release created in PENDING_REVIEW.');
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to create admit card.');
    }
  }

  async function handleVerify(id: string, targetState: string) {
    try {
      await adminApi.verifyAdmitCard(id, targetState);
      setNotice(`Admit card status updated to ${targetState}.`);
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to update admit card.');
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Admit Card Management</h1>
        <p className="mt-1 text-sm text-slate-600">
          Publish verified official admit card and hall ticket download links with authority attribution.
        </p>
      </div>

      {notice && <p className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-900">{notice}</p>}
      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      <form onSubmit={handleCreate} className="space-y-3 rounded-xl border border-slate-200 bg-white p-4">
        <h2 className="text-sm font-semibold text-slate-900">Add Admit Card Release</h2>
        <div className="grid gap-3 md:grid-cols-2">
          <input
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            required
            placeholder="Admit Card Title"
            className="rounded-lg border border-slate-300 px-3 py-2 text-xs"
          />
          <input
            value={authorityName}
            onChange={(e) => setAuthorityName(e.target.value)}
            required
            placeholder="Authority Name (e.g. SSC, CGPSC, RRB Bilaspur)"
            className="rounded-lg border border-slate-300 px-3 py-2 text-xs"
          />
          <input
            value={officialUrl}
            onChange={(e) => setOfficialUrl(e.target.value)}
            required
            type="url"
            placeholder="https://official-authority.gov.in/admit-card"
            className="rounded-lg border border-slate-300 px-3 py-2 text-xs"
          />
          <input
            value={stateCode}
            onChange={(e) => setStateCode(e.target.value)}
            placeholder="State Code (IN, CG, MP, UP…)"
            className="rounded-lg border border-slate-300 px-3 py-2 text-xs"
          />
        </div>
        <textarea
          value={summary}
          onChange={(e) => setSummary(e.target.value)}
          required
          rows={2}
          placeholder="Short official download instructions…"
          className="w-full rounded-lg border border-slate-300 px-3 py-2 text-xs"
        />
        <button
          type="submit"
          className="rounded-lg bg-blue-700 px-4 py-2 text-xs font-semibold text-white hover:bg-blue-800"
        >
          Save Admit Card Draft
        </button>
      </form>

      <div className="space-y-3">
        {items.map((item) => (
          <div
            key={item.id}
            className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white p-4"
          >
            <div>
              <span className="rounded bg-blue-50 px-2 py-0.5 text-[11px] font-semibold text-blue-700">
                {item.authorityName} · {item.stateCode} · {item.verificationStatus}
              </span>
              <p className="mt-1 font-semibold text-slate-900">{item.title}</p>
              <p className="text-xs text-slate-600">{item.summary}</p>
              <a href={item.officialUrl} target="_blank" rel="noreferrer" className="text-xs text-blue-600 underline">
                {item.officialUrl}
              </a>
            </div>
            {item.verificationStatus !== 'PUBLISHED' && (
              <button
                type="button"
                onClick={() => handleVerify(item.id, 'PUBLISHED')}
                className="rounded-lg bg-emerald-600 px-3 py-1.5 text-xs font-semibold text-white"
              >
                Approve & Publish
              </button>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}
