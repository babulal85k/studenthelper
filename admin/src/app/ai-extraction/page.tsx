'use client';

import { useEffect, useState } from 'react';
import { adminApi } from '@/lib/admin-api';

type ExtractedSummary = Awaited<ReturnType<typeof adminApi.listExtractedRecords>>[number];
type ExtractedDetail = Awaited<ReturnType<typeof adminApi.getExtractedRecord>>;
type ChangeEventRow = Awaited<ReturnType<typeof adminApi.listChangeEvents>>[number];

export default function AiExtractionPage() {
  const [records, setRecords] = useState<ExtractedSummary[]>([]);
  const [changeEvents, setChangeEvents] = useState<ChangeEventRow[]>([]);
  const [selected, setSelected] = useState<ExtractedDetail | null>(null);
  const [providers, setProviders] = useState<{
    aiProvider: string;
    ocrProvider: string;
    directAutoPublishAllowed: boolean;
  } | null>(null);
  const [statusFilter, setStatusFilter] = useState('');
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    try {
      const [recs, prov, events] = await Promise.all([
        adminApi.listExtractedRecords(statusFilter || undefined),
        adminApi.getAiExtractionProviders(),
        adminApi.listChangeEvents({ requiresReview: true }),
      ]);
      setRecords(recs);
      setProviders(prov);
      setChangeEvents(events);
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load AI extraction records.');
    }
  }

  async function handleRunDedup(recordId: string) {
    setError(null);
    setNotice(null);
    try {
      const res = await adminApi.evaluateDeduplication(recordId);
      setNotice(
        `Deduplication: ${res.classification} (${res.changeEvents.length} change event(s), revision ${res.revisionNumber ?? '—'}).`,
      );
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Deduplication check failed.');
    }
  }

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [statusFilter]);

  async function inspectRecord(id: string) {
    try {
      setSelected(await adminApi.getExtractedRecord(id));
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load record evidence.');
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">AI Structured Extraction Engine</h1>
          <p className="mt-1 text-sm text-slate-600">
            Extracts all 18 recruitment schema fields with page-level supporting document quotes. AI extraction is never verification — every record enters the Human Verification Queue.
          </p>
        </div>
        {providers && (
          <div className="rounded-xl border border-slate-200 bg-white px-4 py-2.5 text-xs text-slate-700">
            <div>
              AI Provider: <span className="font-semibold text-blue-700">{providers.aiProvider}</span>
            </div>
            <div>
              OCR Provider: <span className="font-semibold text-slate-900">{providers.ocrProvider}</span>
            </div>
            <div className="text-emerald-700">
              Auto-Publish: {providers.directAutoPublishAllowed ? 'Enabled' : 'Disabled (Verification Required)'}
            </div>
          </div>
        )}
      </div>

      {notice && <p className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-900">{notice}</p>}
      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      {changeEvents.length > 0 && (
        <div className="rounded-xl border border-amber-200 bg-amber-50/60 p-4">
          <h2 className="text-sm font-semibold text-amber-950">
            Detected Change Events Pending Review ({changeEvents.length})
          </h2>
          <div className="mt-2 space-y-2">
            {changeEvents.slice(0, 6).map((evt) => (
              <div
                key={evt.id}
                className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-amber-200 bg-white px-3 py-2 text-xs"
              >
                <div>
                  <span className="mr-2 rounded bg-amber-100 px-2 py-0.5 font-semibold text-amber-900">
                    {evt.changeType}
                  </span>
                  <span className="text-slate-800">{evt.summary}</span>
                </div>
                <span className="text-[11px] text-slate-500">
                  {evt.source?.authority.code ?? 'OFFICIAL'}
                </span>
              </div>
            ))}
          </div>
        </div>
      )}

      <div className="flex items-center gap-3">
        <select
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
          className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs"
        >
          <option value="">All Verification States</option>
          <option value="EXTRACTED">EXTRACTED</option>
          <option value="PENDING_REVIEW">PENDING_REVIEW</option>
          <option value="VERIFIED">VERIFIED</option>
          <option value="REJECTED">REJECTED</option>
        </select>
      </div>

      <div className="grid gap-6 lg:grid-cols-2">
        <div className="space-y-3">
          {records.length === 0 ? (
            <div className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-600">
              No extracted recruitment records yet. Process a PDF in Document Processing and run AI Extraction.
            </div>
          ) : (
            records.map((rec) => (
              <button
                key={rec.id}
                type="button"
                onClick={() => inspectRecord(rec.id)}
                className={`w-full rounded-xl border p-4 text-left transition ${
                  selected?.id === rec.id
                    ? 'border-blue-600 bg-blue-50/40'
                    : 'border-slate-200 bg-white hover:border-blue-300'
                }`}
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="rounded bg-indigo-50 px-2 py-0.5 text-[11px] font-semibold text-indigo-700">
                    {rec.authorityCode}
                  </span>
                  <span className="rounded bg-amber-50 px-2 py-0.5 text-[11px] font-semibold text-amber-800">
                    {rec.verificationState}
                  </span>
                </div>
                <p className="mt-2 font-semibold text-slate-900">{rec.title}</p>
                <p className="mt-1 text-xs text-slate-600">
                  Ref: {rec.referenceNumber ?? 'Missing — requires review'} · Provider: {rec.aiProvider}
                </p>
                <div className="mt-2 flex flex-wrap gap-3 text-[11px] text-slate-500">
                  <span>Confidence: {Math.round(rec.overallConfidence * 100)}%</span>
                  <span>Evidence fields: {rec._count?.evidence ?? 0}</span>
                  <span className={rec.missingFields.length > 0 ? 'font-medium text-amber-700' : 'text-emerald-700'}>
                    Missing fields: {rec.missingFields.length}
                  </span>
                </div>
              </button>
            ))
          )}
        </div>

        <div className="rounded-xl border border-slate-200 bg-white p-5">
          {!selected ? (
            <p className="text-sm text-slate-500">
              Select an extracted record to inspect page-level evidence, confidence scores, and missing fields requiring human review.
            </p>
          ) : (
            <div className="space-y-4">
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div>
                  <h2 className="text-lg font-bold text-slate-900">{selected.title}</h2>
                  <p className="text-xs text-slate-600">
                    Authority: {selected.authorityCode} · State: {selected.verificationState} · Confidence:{' '}
                    {Math.round(selected.overallConfidence * 100)}%
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => handleRunDedup(selected.id)}
                  className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white hover:bg-slate-800"
                >
                  Check Duplicates & Changes
                </button>
              </div>

              {selected.missingFields.length > 0 && (
                <div className="rounded-lg border border-amber-200 bg-amber-50 p-3">
                  <p className="text-xs font-semibold text-amber-900">
                    Fields Missing / Requiring Human Verification ({selected.missingFields.length})
                  </p>
                  <p className="mt-1 text-xs text-amber-800">{selected.missingFields.join(', ')}</p>
                </div>
              )}

              <div>
                <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                  Page-Level Evidence ({selected.evidence.length})
                </h3>
                <div className="mt-2 max-h-[420px] space-y-2 overflow-y-auto pr-1">
                  {selected.evidence.map((ev) => (
                    <div key={ev.id} className="rounded-lg border border-slate-200 p-3 text-xs">
                      <div className="flex items-center justify-between gap-2">
                        <span className="font-semibold text-slate-900">{ev.fieldName}</span>
                        <span className="text-[11px] text-slate-500">
                          Page {ev.pageNumber ?? '—'} · {ev.extractionMethod} ·{' '}
                          {Math.round(ev.confidenceScore * 100)}%
                        </span>
                      </div>
                      <p className="mt-1 font-medium text-blue-800">{ev.originalValue ?? 'null'}</p>
                      {ev.supportingText && (
                        <p className="mt-1 rounded bg-slate-50 p-2 font-mono text-[11px] text-slate-700">
                          &ldquo;{ev.supportingText}&rdquo;
                        </p>
                      )}
                    </div>
                  ))}
                </div>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
