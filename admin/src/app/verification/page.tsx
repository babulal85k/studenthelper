'use client';

import { useEffect, useState } from 'react';
import { adminApi, type AdminRecruitmentDto } from '@/lib/admin-api';

type CenterQueueItem = Awaited<ReturnType<typeof adminApi.listVerificationCenterQueue>>[number];
type Dossier = Awaited<ReturnType<typeof adminApi.getVerificationDossier>>;

const NEXT_ACTIONS: Record<string, Array<{ target: string; label: string; style: string }>> = {
  DRAFT: [
    { target: 'PENDING_REVIEW', label: 'Submit for Review', style: 'bg-blue-600 text-white' },
    { target: 'REJECTED', label: 'Reject', style: 'border border-red-300 text-red-700' },
  ],
  DISCOVERED: [
    { target: 'PENDING_REVIEW', label: 'Move to Pending Review', style: 'bg-blue-600 text-white' },
    { target: 'REJECTED', label: 'Reject', style: 'border border-red-300 text-red-700' },
  ],
  EXTRACTED: [
    { target: 'PENDING_REVIEW', label: 'Move to Pending Review', style: 'bg-blue-600 text-white' },
    { target: 'REJECTED', label: 'Reject', style: 'border border-red-300 text-red-700' },
  ],
  PENDING_REVIEW: [
    { target: 'VERIFIED', label: 'Mark Verified', style: 'bg-emerald-600 text-white' },
    { target: 'REJECTED', label: 'Reject', style: 'border border-red-300 text-red-700' },
  ],
  VERIFIED: [
    { target: 'PUBLISHED', label: 'Publish Live', style: 'bg-blue-700 text-white' },
    { target: 'WITHDRAWN', label: 'Withdraw', style: 'border border-red-300 text-red-700' },
  ],
};

export default function VerificationQueuePage() {
  const [tab, setTab] = useState<'center' | 'recruitments'>('center');
  const [centerQueue, setCenterQueue] = useState<CenterQueueItem[]>([]);
  const [selectedDossier, setSelectedDossier] = useState<Dossier | null>(null);
  const [statusFilter, setStatusFilter] = useState('PENDING_REVIEW');
  const [correctionDrafts, setCorrectionDrafts] = useState<Record<string, string>>({});
  const [reviewNotes, setReviewNotes] = useState('');

  const [recruitmentQueue, setRecruitmentQueue] = useState<AdminRecruitmentDto[]>([]);
  const [commentById, setCommentById] = useState<Record<string, string>>({});
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  async function loadAll() {
    setLoading(true);
    try {
      const [cq, rq] = await Promise.all([
        adminApi.listVerificationCenterQueue(statusFilter || undefined),
        adminApi.getVerificationQueue(),
      ]);
      setCenterQueue(cq);
      setRecruitmentQueue(rq);
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load verification queue.');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    loadAll();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [statusFilter]);

  async function openDossier(queueItemId: string) {
    setError(null);
    try {
      const d = await adminApi.getVerificationDossier(queueItemId);
      setSelectedDossier(d);
      setReviewNotes(d.queueItem.reviewNotes ?? '');
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load verification dossier.');
    }
  }

  async function handleSaveCorrection(evidenceId: string) {
    const val = correctionDrafts[evidenceId]?.trim();
    if (!val || !selectedDossier) return;
    setError(null);
    setNotice(null);
    try {
      await adminApi.correctEvidenceField(evidenceId, { correctedValue: val });
      setNotice('Saved human correction (original extracted value preserved in revision history).');
      await openDossier(selectedDossier.queueItem.id);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to save field correction.');
    }
  }

  async function handleDecision(decision: 'APPROVE' | 'REJECT' | 'REQUEST_CORRECTION' | 'WITHDRAW') {
    if (!selectedDossier) return;
    setError(null);
    setNotice(null);
    try {
      const res = await adminApi.submitVerificationDecision(selectedDossier.queueItem.id, {
        decision,
        reviewNotes: reviewNotes.trim() || undefined,
      });
      setNotice(
        `Decision '${decision}' recorded -> status=${res.status}, badge=${res.officialVerificationBadge}.`,
      );
      await loadAll();
      await openDossier(selectedDossier.queueItem.id);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Verification decision failed.');
    }
  }

  async function handlePublishExtracted(extractedRecordId: string) {
    if (!selectedDossier) return;
    setError(null);
    setNotice(null);
    try {
      const res = await adminApi.publishVerifiedExtractedRecord(extractedRecordId, {
        comment: reviewNotes.trim() || undefined,
      });
      setNotice(
        `Published live to StudentHelper! Recruitment ${res.referenceNumber} (v${res.revisionNumber}) indexed in PostgreSQL & Typesense.`,
      );
      await loadAll();
      await openDossier(selectedDossier.queueItem.id);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Publishing recruitment failed.');
    }
  }

  async function handleRecruitmentTransition(id: string, targetState: string) {
    setError(null);
    setNotice(null);
    try {
      await adminApi.transitionRecruitment(id, {
        targetState,
        comment: commentById[id] || undefined,
      });
      setNotice(`Transitioned recruitment to ${targetState} and recorded audit log.`);
      await loadAll();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Transition failed.');
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Human Verification Center</h1>
          <p className="mt-1 text-sm text-slate-600">
            Compare original official PDFs and page-level quotes side-by-side against extracted fields. Only human-approved records receive OFFICIALLY_VERIFIED status.
          </p>
        </div>
        <div className="flex rounded-lg border border-slate-300 bg-white p-1 text-xs font-semibold">
          <button
            type="button"
            onClick={() => setTab('center')}
            className={`rounded-md px-3 py-1.5 ${
              tab === 'center' ? 'bg-blue-700 text-white' : 'text-slate-700'
            }`}
          >
            Evidence Verification ({centerQueue.length})
          </button>
          <button
            type="button"
            onClick={() => setTab('recruitments')}
            className={`rounded-md px-3 py-1.5 ${
              tab === 'recruitments' ? 'bg-blue-700 text-white' : 'text-slate-700'
            }`}
          >
            Recruitment Lifecycle ({recruitmentQueue.length})
          </button>
        </div>
      </div>

      {notice && (
        <div className="rounded-lg border border-emerald-200 bg-emerald-50 p-3 text-sm text-emerald-900">
          {notice}
        </div>
      )}
      {error && (
        <div className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800">
          {error}
        </div>
      )}

      {tab === 'center' ? (
        <div className="space-y-4">
          <div className="flex items-center gap-3">
            <select
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
              className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs"
            >
              <option value="PENDING_REVIEW">PENDING_REVIEW</option>
              <option value="VERIFIED">VERIFIED</option>
              <option value="REJECTED">REJECTED</option>
              <option value="WITHDRAWN">WITHDRAWN</option>
              <option value="">All Queue Statuses</option>
            </select>
          </div>

          <div className="grid gap-6 lg:grid-cols-12">
            <div className="space-y-3 lg:col-span-4">
              {loading ? (
                <p className="text-sm text-slate-500">Loading verification queue…</p>
              ) : centerQueue.length === 0 ? (
                <div className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-600">
                  No extracted evidence items matching this status.
                </div>
              ) : (
                centerQueue.map((item) => (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => openDossier(item.id)}
                    className={`w-full rounded-xl border p-4 text-left transition ${
                      selectedDossier?.queueItem.id === item.id
                        ? 'border-blue-600 bg-blue-50/40'
                        : 'border-slate-200 bg-white hover:border-blue-300'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2 text-[11px] font-semibold">
                      <span className="rounded bg-slate-100 px-2 py-0.5 text-slate-800">
                        {item.entityType}
                      </span>
                      <span className="rounded bg-amber-100 px-2 py-0.5 text-amber-900">
                        {item.status} · P{item.priority}
                      </span>
                    </div>
                    <p className="mt-2 text-sm font-semibold text-slate-900">
                      {item.extractedRecord?.title ?? item.entityId}
                    </p>
                    <p className="mt-1 text-xs text-slate-600">
                      {item.extractedRecord?.authorityCode ?? 'OFFICIAL'} · Ref:{' '}
                      {item.extractedRecord?.referenceNumber ?? 'Needs verification'}
                    </p>
                  </button>
                ))
              )}
            </div>

            <div className="rounded-xl border border-slate-200 bg-white p-5 lg:col-span-8">
              {!selectedDossier ? (
                <p className="text-sm text-slate-500">
                  Select a queue item to compare original source document text & PDF evidence side-by-side with extracted fields.
                </p>
              ) : (
                <div className="space-y-5">
                  <div className="flex flex-wrap items-start justify-between gap-3 border-b border-slate-200 pb-4">
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <span
                          className={`rounded-full px-2.5 py-0.5 text-[11px] font-bold ${
                            selectedDossier.officialVerificationBadge === 'OFFICIALLY_VERIFIED'
                              ? 'bg-emerald-100 text-emerald-800'
                              : 'bg-amber-100 text-amber-900'
                          }`}
                        >
                          {selectedDossier.officialVerificationBadge}
                        </span>
                        <span className="text-xs text-slate-500">
                          Queue Status: {selectedDossier.queueItem.status}
                        </span>
                      </div>
                      <h2 className="mt-2 text-lg font-bold text-slate-900">
                        {selectedDossier.extractedRecord?.title ?? selectedDossier.queueItem.entityId}
                      </h2>
                    </div>
                    <div className="flex flex-wrap gap-2 text-xs">
                      {selectedDossier.extractedRecord?.sourceUrl && (
                        <a
                          href={selectedDossier.extractedRecord.sourceUrl}
                          target="_blank"
                          rel="noreferrer"
                          className="rounded-lg border border-blue-200 bg-blue-50 px-3 py-1.5 font-semibold text-blue-700 hover:bg-blue-100"
                        >
                          Open Official Source
                        </a>
                      )}
                      {selectedDossier.sourceDocument?.originalUrl && (
                        <a
                          href={selectedDossier.sourceDocument.originalUrl}
                          target="_blank"
                          rel="noreferrer"
                          className="rounded-lg border border-slate-300 px-3 py-1.5 font-semibold text-slate-700 hover:bg-slate-50"
                        >
                          Open Original PDF
                        </a>
                      )}
                    </div>
                  </div>

                  {/* Side-by-side comparison */}
                  <div className="grid gap-4 xl:grid-cols-2">
                    <div className="space-y-3">
                      <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                        Extracted Fields & Page Evidence ({selectedDossier.evidence.length})
                      </h3>
                      {selectedDossier.extractedRecord &&
                        selectedDossier.extractedRecord.missingFields.length > 0 && (
                          <div className="rounded-lg border border-amber-200 bg-amber-50 p-2.5 text-xs text-amber-900">
                            <strong>Missing fields requiring review:</strong>{' '}
                            {selectedDossier.extractedRecord.missingFields.join(', ')}
                          </div>
                        )}
                      <div className="max-h-[420px] space-y-2.5 overflow-y-auto pr-1">
                        {selectedDossier.evidence.map((ev) => (
                          <div key={ev.id} className="rounded-lg border border-slate-200 p-3 text-xs">
                            <div className="flex items-center justify-between gap-2">
                              <span className="font-semibold text-slate-900">{ev.fieldName}</span>
                              <span className="text-[11px] text-slate-500">
                                Page {ev.pageNumber ?? '—'} · {ev.extractionMethod}
                              </span>
                            </div>
                            <p className="mt-1 text-slate-700">
                              Original:{' '}
                              <span className="font-semibold text-blue-800">
                                {ev.originalValue ?? 'null'}
                              </span>
                            </p>
                            {ev.correctedValue && (
                              <p className="text-emerald-800">
                                Corrected: <span className="font-semibold">{ev.correctedValue}</span>
                              </p>
                            )}
                            {ev.supportingText && (
                              <p className="mt-1 rounded bg-slate-50 p-1.5 font-mono text-[11px] text-slate-600">
                                &ldquo;{ev.supportingText}&rdquo;
                              </p>
                            )}
                            <div className="mt-2 flex gap-2">
                              <input
                                value={correctionDrafts[ev.id] ?? ''}
                                onChange={(e) =>
                                  setCorrectionDrafts((prev) => ({
                                    ...prev,
                                    [ev.id]: e.target.value,
                                  }))
                                }
                                placeholder="Correct value…"
                                className="flex-1 rounded border border-slate-300 px-2 py-1 text-xs"
                              />
                              <button
                                type="button"
                                onClick={() => handleSaveCorrection(ev.id)}
                                className="rounded bg-slate-800 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-slate-700"
                              >
                                Correct
                              </button>
                            </div>
                          </div>
                        ))}
                      </div>
                    </div>

                    <div className="space-y-3">
                      <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                        Original Document Extract & Revision History
                      </h3>
                      {selectedDossier.sourceDocument ? (
                        <div className="rounded-lg border border-slate-200 bg-slate-50 p-3">
                          <p className="text-xs font-semibold text-slate-800">
                            {selectedDossier.sourceDocument.fileName} (Pages:{' '}
                            {selectedDossier.sourceDocument.pageCount ?? '—'}, OCR:{' '}
                            {selectedDossier.sourceDocument.usedOcr ? 'Yes' : 'No'})
                          </p>
                          <pre className="mt-2 max-h-60 overflow-y-auto whitespace-pre-wrap rounded bg-white p-2 font-mono text-[11px] text-slate-700">
                            {selectedDossier.sourceDocument.extractedTextPreview ||
                              'No extracted text preview available.'}
                          </pre>
                        </div>
                      ) : (
                        <p className="text-xs text-slate-500">No source document attached.</p>
                      )}

                      <div className="rounded-lg border border-slate-200 p-3">
                        <p className="text-xs font-semibold text-slate-800">
                          Previous Revisions ({selectedDossier.revisions.length})
                        </p>
                        <div className="mt-2 max-h-36 space-y-1.5 overflow-y-auto text-[11px] text-slate-600">
                          {selectedDossier.revisions.length === 0 ? (
                            <p>No prior revisions recorded.</p>
                          ) : (
                            selectedDossier.revisions.map((rev) => (
                              <div key={rev.id} className="rounded bg-slate-50 px-2 py-1">
                                <span className="font-semibold text-slate-900">
                                  Rev #{rev.revision}
                                </span>{' '}
                                by {rev.createdBy} · {new Date(rev.createdAt).toLocaleString()}
                              </div>
                            ))
                          )}
                        </div>
                      </div>
                    </div>
                  </div>

                  {/* Reviewer Actions */}
                  <div className="space-y-3 border-t border-slate-200 pt-4">
                    <textarea
                      value={reviewNotes}
                      onChange={(e) => setReviewNotes(e.target.value)}
                      rows={2}
                      placeholder="Reviewer notes (required when requesting corrections)…"
                      className="w-full rounded-lg border border-slate-300 px-3 py-2 text-xs"
                    />
                    <div className="flex flex-wrap gap-2">
                      <button
                        type="button"
                        onClick={() => handleDecision('APPROVE')}
                        className="rounded-lg bg-emerald-600 px-4 py-2 text-xs font-semibold text-white hover:bg-emerald-700"
                      >
                        Approve (OFFICIALLY_VERIFIED)
                      </button>
                      {selectedDossier.extractedRecord &&
                        selectedDossier.extractedRecord.verificationState === 'VERIFIED' && (
                          <button
                            type="button"
                            onClick={() =>
                              handlePublishExtracted(selectedDossier.extractedRecord!.id)
                            }
                            className="rounded-lg bg-blue-700 px-4 py-2 text-xs font-semibold text-white hover:bg-blue-800"
                          >
                            Publish Live to StudentHelper
                          </button>
                        )}
                      <button
                        type="button"
                        onClick={() => handleDecision('REQUEST_CORRECTION')}
                        className="rounded-lg bg-amber-600 px-4 py-2 text-xs font-semibold text-white hover:bg-amber-700"
                      >
                        Request Corrections
                      </button>
                      <button
                        type="button"
                        onClick={() => handleDecision('REJECT')}
                        className="rounded-lg border border-red-300 px-4 py-2 text-xs font-semibold text-red-700 hover:bg-red-50"
                      >
                        Reject
                      </button>
                      <button
                        type="button"
                        onClick={() => handleDecision('WITHDRAW')}
                        className="rounded-lg border border-slate-300 px-4 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
                      >
                        Withdraw
                      </button>
                    </div>
                  </div>
                </div>
              )}
            </div>
          </div>
        </div>
      ) : loading ? (
        <p className="text-sm text-slate-500">Loading recruitment verification queue…</p>
      ) : recruitmentQueue.length === 0 ? (
        <div className="rounded-xl border border-slate-200 bg-white p-8 text-center text-sm text-slate-600">
          No recruitments currently awaiting verification.
        </div>
      ) : (
        <div className="space-y-4">
          {recruitmentQueue.map((item) => {
            const actions = NEXT_ACTIONS[item.verificationState] ?? [];
            return (
              <article
                key={item.id}
                className="rounded-xl border border-slate-200 bg-white p-5 shadow-xs"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="text-xs font-semibold text-blue-700">
                    {item.authority.code} • {item.referenceNumber}
                  </span>
                  <span className="rounded-full bg-amber-100 px-3 py-0.5 text-xs font-semibold text-amber-900">
                    {item.verificationState} (v{item.revisionNumber})
                  </span>
                </div>
                <h2 className="mt-2 text-lg font-semibold text-slate-900">{item.title}</h2>

                {item.officialLinks && item.officialLinks.length > 0 && (
                  <div className="mt-2 flex flex-wrap gap-3 text-xs">
                    {item.officialLinks.map((link) => (
                      <a
                        key={`${item.id}-${link.url}`}
                        href={link.url}
                        target="_blank"
                        rel="noreferrer"
                        className="font-medium text-blue-600 underline"
                      >
                        Open {link.linkType} Link
                      </a>
                    ))}
                  </div>
                )}

                <div className="mt-4 flex flex-wrap items-center gap-3">
                  <input
                    value={commentById[item.id] ?? ''}
                    onChange={(e) =>
                      setCommentById((prev) => ({ ...prev, [item.id]: e.target.value }))
                    }
                    placeholder="Verification notes or rejection reason…"
                    className="min-w-64 flex-1 rounded-lg border border-slate-300 px-3 py-2 text-sm"
                  />
                  {actions.map((act) => (
                    <button
                      key={act.target}
                      type="button"
                      onClick={() => handleRecruitmentTransition(item.id, act.target)}
                      className={`rounded-lg px-3.5 py-2 text-xs font-semibold ${act.style}`}
                    >
                      {act.label}
                    </button>
                  ))}
                </div>
              </article>
            );
          })}
        </div>
      )}
    </div>
  );
}
