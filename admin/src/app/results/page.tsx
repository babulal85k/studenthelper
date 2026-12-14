'use client';

import { useEffect, useState } from 'react';
import { adminApi, type AdminRecruitmentDto } from '@/lib/admin-api';

type ResultItem = Awaited<ReturnType<typeof adminApi.listAdminResults>>['items'][number];
type CutoffItem = Awaited<ReturnType<typeof adminApi.listCutoffs>>[number];

export default function ResultsManagementPage() {
  const [results, setResults] = useState<ResultItem[]>([]);
  const [cutoffs, setCutoffs] = useState<CutoffItem[]>([]);
  const [recruitments, setRecruitments] = useState<AdminRecruitmentDto[]>([]);
  const [recruitmentId, setRecruitmentId] = useState('');
  const [title, setTitle] = useState('');
  const [officialUrl, setOfficialUrl] = useState('');
  const [stageName, setStageName] = useState('Tier-I');
  const [categoryCode, setCategoryCode] = useState('UR');
  const [cutoffScore, setCutoffScore] = useState('');
  const [maxScore, setMaxScore] = useState('200');
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    try {
      const [res, cut, recs] = await Promise.all([
        adminApi.listAdminResults(),
        adminApi.listCutoffs(),
        adminApi.listRecruitments(),
      ]);
      setResults(res.items);
      setCutoffs(cut);
      setRecruitments(recs);
      if (!recruitmentId && recs.length > 0) setRecruitmentId(recs[0].id);
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load results.');
    }
  }

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function handleCreateResult(e: React.FormEvent) {
    e.preventDefault();
    setNotice(null);
    setError(null);
    try {
      await adminApi.createResultDraft({ recruitmentId, title, officialUrl });
      setTitle('');
      setOfficialUrl('');
      setNotice('Result / merit list draft created in PENDING_REVIEW.');
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to create result.');
    }
  }

  async function handleCreateCutoff(e: React.FormEvent) {
    e.preventDefault();
    setNotice(null);
    setError(null);
    try {
      await adminApi.createCutoff({
        recruitmentId,
        stageName,
        categoryCode,
        cutoffScore: Number(cutoffScore),
        maxScore: maxScore ? Number(maxScore) : undefined,
      });
      setCutoffScore('');
      setNotice('Cutoff record saved.');
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to save cutoff.');
    }
  }

  async function handleVerify(id: string, targetState: string) {
    try {
      await adminApi.verifyResult(id, targetState);
      setNotice(`Result updated to ${targetState}.`);
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to update result status.');
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Results, Merit Lists & Cutoffs</h1>
        <p className="mt-1 text-sm text-slate-600">
          Manage official results, merit lists, selection lists, and category-wise cutoff marks linked to verified recruitments.
        </p>
      </div>

      {notice && <p className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-900">{notice}</p>}
      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      <div className="grid gap-6 lg:grid-cols-2">
        <form onSubmit={handleCreateResult} className="space-y-3 rounded-xl border border-slate-200 bg-white p-4">
          <h2 className="text-sm font-semibold text-slate-900">Add Result / Merit List (Pending Verification)</h2>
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
            placeholder="Result / Merit List Title"
            className="w-full rounded-lg border border-slate-300 px-3 py-2 text-xs"
          />
          <input
            value={officialUrl}
            onChange={(e) => setOfficialUrl(e.target.value)}
            required
            type="url"
            placeholder="https://official-authority.gov.in/result.pdf"
            className="w-full rounded-lg border border-slate-300 px-3 py-2 text-xs"
          />
          <button
            type="submit"
            className="rounded-lg bg-blue-700 px-4 py-2 text-xs font-semibold text-white hover:bg-blue-800"
          >
            Save Result Draft
          </button>
        </form>

        <form onSubmit={handleCreateCutoff} className="space-y-3 rounded-xl border border-slate-200 bg-white p-4">
          <h2 className="text-sm font-semibold text-slate-900">Record Category-Wise Cutoff Marks</h2>
          <div className="grid grid-cols-2 gap-2">
            <input
              value={stageName}
              onChange={(e) => setStageName(e.target.value)}
              required
              placeholder="Stage (e.g. Prelims / Tier-I)"
              className="rounded-lg border border-slate-300 px-3 py-2 text-xs"
            />
            <input
              value={categoryCode}
              onChange={(e) => setCategoryCode(e.target.value)}
              required
              placeholder="Category (UR/OBC/SC/ST/EWS)"
              className="rounded-lg border border-slate-300 px-3 py-2 text-xs"
            />
            <input
              value={cutoffScore}
              onChange={(e) => setCutoffScore(e.target.value)}
              required
              type="number"
              step="0.01"
              placeholder="Cutoff Score"
              className="rounded-lg border border-slate-300 px-3 py-2 text-xs"
            />
            <input
              value={maxScore}
              onChange={(e) => setMaxScore(e.target.value)}
              type="number"
              step="0.01"
              placeholder="Max Score"
              className="rounded-lg border border-slate-300 px-3 py-2 text-xs"
            />
          </div>
          <button
            type="submit"
            className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-semibold text-white hover:bg-slate-800"
          >
            Save Cutoff Marks
          </button>
        </form>
      </div>

      <div className="space-y-3">
        <h2 className="text-sm font-semibold text-slate-900">Results ({results.length})</h2>
        {results.map((r) => (
          <div
            key={r.id}
            className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white p-4"
          >
            <div>
              <span className="rounded bg-blue-50 px-2 py-0.5 text-[11px] font-semibold text-blue-700">
                {r.authorityCode} · {r.verificationStatus}
              </span>
              <p className="mt-1 font-semibold text-slate-900">{r.title}</p>
              <a href={r.officialUrl} target="_blank" rel="noreferrer" className="text-xs text-blue-600 underline">
                {r.officialUrl}
              </a>
            </div>
            {r.verificationStatus !== 'PUBLISHED' && (
              <div className="flex gap-2">
                <button
                  type="button"
                  onClick={() => handleVerify(r.id, 'PUBLISHED')}
                  className="rounded-lg bg-emerald-600 px-3 py-1.5 text-xs font-semibold text-white"
                >
                  Approve & Publish
                </button>
                <button
                  type="button"
                  onClick={() => handleVerify(r.id, 'REJECTED')}
                  className="rounded-lg border border-red-300 px-3 py-1.5 text-xs font-semibold text-red-700"
                >
                  Reject
                </button>
              </div>
            )}
          </div>
        ))}
      </div>

      {cutoffs.length > 0 && (
        <div className="rounded-xl border border-slate-200 bg-white p-4">
          <h2 className="text-sm font-semibold text-slate-900">Recorded Cutoff Marks ({cutoffs.length})</h2>
          <div className="mt-2 grid gap-2 sm:grid-cols-3">
            {cutoffs.map((c) => (
              <div key={c.id} className="rounded-lg border border-slate-200 p-2.5 text-xs">
                <p className="font-semibold text-slate-900">
                  {c.authorityCode} · {c.stageName} · {c.categoryCode}
                </p>
                <p className="text-slate-600">
                  Score: <strong>{c.cutoffScore}</strong>
                  {c.maxScore ? ` / ${c.maxScore}` : ''}
                </p>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
