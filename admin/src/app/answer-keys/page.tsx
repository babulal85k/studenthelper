'use client';

import { useEffect, useState } from 'react';
import { adminApi, type AdminRecruitmentDto } from '@/lib/admin-api';

type AnswerKeyItem = Awaited<ReturnType<typeof adminApi.listAdminAnswerKeys>>['items'][number];

export default function AnswerKeysManagementPage() {
  const [items, setItems] = useState<AnswerKeyItem[]>([]);
  const [recruitments, setRecruitments] = useState<AdminRecruitmentDto[]>([]);
  const [recruitmentId, setRecruitmentId] = useState('');
  const [title, setTitle] = useState('');
  const [officialUrl, setOfficialUrl] = useState('');
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    try {
      const [keys, recs] = await Promise.all([
        adminApi.listAdminAnswerKeys(),
        adminApi.listRecruitments(),
      ]);
      setItems(keys.items);
      setRecruitments(recs);
      if (!recruitmentId && recs.length > 0) setRecruitmentId(recs[0].id);
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load answer keys.');
    }
  }

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault();
    setNotice(null);
    setError(null);
    try {
      await adminApi.createAnswerKeyDraft({ recruitmentId, title, officialUrl });
      setTitle('');
      setOfficialUrl('');
      setNotice('Answer key draft created in PENDING_REVIEW.');
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to create answer key.');
    }
  }

  async function handleVerify(id: string, targetState: string) {
    try {
      await adminApi.verifyAnswerKey(id, targetState);
      setNotice(`Answer key updated to ${targetState}.`);
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Verification failed.');
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Answer Key Management</h1>
        <p className="mt-1 text-sm text-slate-600">
          Register and verify provisional & final official answer keys and objection links.
        </p>
      </div>

      {notice && <p className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-900">{notice}</p>}
      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      <form onSubmit={handleCreate} className="space-y-3 rounded-xl border border-slate-200 bg-white p-4">
        <h2 className="text-sm font-semibold text-slate-900">Add Official Answer Key</h2>
        <select
          value={recruitmentId}
          onChange={(e) => setRecruitmentId(e.target.value)}
          required
          className="w-full rounded-lg border border-slate-300 px-3 py-2 text-xs"
        >
          <option value="">Select linked recruitment…</option>
          {recruitments.map((r) => (
            <option key={r.id} value={r.id}>
              {r.authority.code} — {r.title}
            </option>
          ))}
        </select>
        <input
          value={title}
          onChange={(e) => setTitle(e.target.value)}
          required
          placeholder="Answer Key Title (e.g. Provisional Answer Key Set A-D)"
          className="w-full rounded-lg border border-slate-300 px-3 py-2 text-xs"
        />
        <input
          value={officialUrl}
          onChange={(e) => setOfficialUrl(e.target.value)}
          required
          type="url"
          placeholder="https://official-authority.gov.in/answer-key.pdf"
          className="w-full rounded-lg border border-slate-300 px-3 py-2 text-xs"
        />
        <button
          type="submit"
          className="rounded-lg bg-blue-700 px-4 py-2 text-xs font-semibold text-white hover:bg-blue-800"
        >
          Save Answer Key Draft
        </button>
      </form>

      <div className="space-y-3">
        {items.map((k) => (
          <div
            key={k.id}
            className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white p-4"
          >
            <div>
              <span className="rounded bg-blue-50 px-2 py-0.5 text-[11px] font-semibold text-blue-700">
                {k.authorityCode} · {k.verificationStatus}
              </span>
              <p className="mt-1 font-semibold text-slate-900">{k.title}</p>
              <a href={k.officialUrl} target="_blank" rel="noreferrer" className="text-xs text-blue-600 underline">
                {k.officialUrl}
              </a>
            </div>
            {k.verificationStatus !== 'PUBLISHED' && (
              <button
                type="button"
                onClick={() => handleVerify(k.id, 'PUBLISHED')}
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
