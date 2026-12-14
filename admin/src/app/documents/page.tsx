'use client';

import { useEffect, useState } from 'react';
import { adminApi } from '@/lib/admin-api';

type DocRow = Awaited<ReturnType<typeof adminApi.listSourceDocuments>>[number];

export default function DocumentProcessingPage() {
  const [docs, setDocs] = useState<DocRow[]>([]);
  const [statusFilter, setStatusFilter] = useState('');
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    try {
      setDocs(await adminApi.listSourceDocuments(statusFilter || undefined));
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load source documents.');
    }
  }

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [statusFilter]);

  async function handleProcess(id: string) {
    setError(null);
    setMessage(null);
    try {
      const res = await adminApi.processSourceDocument(id);
      setMessage(`Processed document: status=${res.extractionStatus}, pages=${res.pageCount ?? '—'}`);
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'PDF extraction failed.');
    }
  }

  async function handleOcr(id: string) {
    setError(null);
    setMessage(null);
    try {
      const res = await adminApi.triggerDocumentOcr(id);
      setMessage(
        res.skipped
          ? `OCR skipped (${res.reason ?? 'native text already available'}).`
          : `Conditional OCR completed using ${res.provider ?? 'provider'}.`,
      );
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Conditional OCR failed.');
    }
  }

  async function handleAiExtract(id: string) {
    setError(null);
    setMessage(null);
    try {
      const res = await adminApi.triggerAiExtraction(id);
      setMessage(
        `Extracted '${res.title}' -> status=${res.verificationState} (confidence ${Math.round(res.overallConfidence * 100)}%, queued for Human Verification).`,
      );
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Structured AI extraction failed.');
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Document Processing & PDF Extraction</h1>
        <p className="mt-1 text-sm text-slate-600">
          Validates binary magic bytes, scans PDFs for unsafe active content, stores original files immutably, and extracts page-level text & tables.
        </p>
      </div>

      {message && <p className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-900">{message}</p>}
      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      <div className="flex items-center gap-3">
        <select
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value)}
          className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs"
        >
          <option value="">All Extraction Statuses</option>
          <option value="PENDING">PENDING</option>
          <option value="COMPLETED">COMPLETED</option>
          <option value="NEEDS_OCR">NEEDS_OCR</option>
          <option value="FAILED">FAILED</option>
        </select>
      </div>

      <div className="space-y-3">
        {docs.length === 0 ? (
          <div className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-600">
            No official documents queued or extracted yet.
          </div>
        ) : (
          docs.map((doc) => (
            <div
              key={doc.id}
              className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-slate-200 bg-white p-4"
            >
              <div className="min-w-0 flex-1 space-y-1">
                <div className="flex flex-wrap items-center gap-2">
                  <p className="font-semibold text-slate-900">{doc.fileName}</p>
                  <span className="rounded bg-blue-50 px-2 py-0.5 text-[11px] font-semibold text-blue-700">
                    {doc.extractionStatus}
                  </span>
                  {doc.safetyScanPassed && (
                    <span className="rounded bg-emerald-50 px-2 py-0.5 text-[11px] font-semibold text-emerald-700">
                      SCAN PASSED
                    </span>
                  )}
                </div>
                <p className="truncate text-xs text-slate-600">{doc.originalUrl}</p>
                <p className="text-[11px] text-slate-500">
                  {doc.source?.authority.code ?? 'OFFICIAL'} · Pages: {doc.pageCount ?? '—'} · Lang:{' '}
                  {doc.detectedLanguage ?? '—'} · OCR: {doc.usedOcr ? 'Yes' : 'No'}
                </p>
                {doc.errorMessage && <p className="text-xs text-red-700">{doc.errorMessage}</p>}
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => handleProcess(doc.id)}
                  className="rounded-lg bg-blue-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-blue-700"
                >
                  Extract PDF
                </button>
                {doc.extractionStatus === 'NEEDS_OCR' && (
                  <button
                    type="button"
                    onClick={() => handleOcr(doc.id)}
                    className="rounded-lg bg-amber-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-amber-700"
                  >
                    Run OCR
                  </button>
                )}
                {doc.extractionStatus === 'COMPLETED' && (
                  <button
                    type="button"
                    onClick={() => handleAiExtract(doc.id)}
                    className="rounded-lg bg-indigo-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-indigo-700"
                  >
                    Extract AI Fields
                  </button>
                )}
              </div>
            </div>
          ))
        )}
      </div>
    </div>
  );
}
