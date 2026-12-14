'use client';

import { useCallback, useEffect, useState } from 'react';
import { adminApi } from '@/lib/admin-api';

type DiscoveryMetrics = Awaited<ReturnType<typeof adminApi.getExamDiscoveryMetrics>>;
type DiscoveryQueueRow = Awaited<ReturnType<typeof adminApi.listDiscoveryExams>>[number];
type ReviewDossier = Awaited<ReturnType<typeof adminApi.getDiscoveryExamReview>>;
type ProposedAuthorityRow = Awaited<ReturnType<typeof adminApi.listProposedAuthorities>>[number];

export default function AutomaticExamDiscoveryPage() {
  const [metrics, setMetrics] = useState<DiscoveryMetrics | null>(null);
  const [exams, setExams] = useState<DiscoveryQueueRow[]>([]);
  const [proposals, setProposals] = useState<ProposedAuthorityRow[]>([]);
  const [statusFilter, setStatusFilter] = useState<string>('');
  const [stateRunFilter, setStateRunFilter] = useState<string>('');
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [activeDossier, setActiveDossier] = useState<ReviewDossier | null>(null);
  const [editingEvidenceId, setEditingEvidenceId] = useState<string | null>(null);
  const [editValue, setEditValue] = useState<string>('');
  const [reviewNotes, setReviewNotes] = useState<string>('');
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [banner, setBanner] = useState<{ tone: 'success' | 'error'; text: string } | null>(null);

  const loadAll = useCallback(async () => {
    setLoading(true);
    try {
      const [m, list, props] = await Promise.all([
        adminApi.getExamDiscoveryMetrics(),
        adminApi.listDiscoveryExams(statusFilter || undefined),
        adminApi.listProposedAuthorities('PENDING'),
      ]);
      setMetrics(m);
      setExams(list);
      setProposals(props);
      setBanner(null);
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text:
          err instanceof Error
            ? `Backend Exam Discovery API unavailable (${err.message}). Start the NestJS backend on localhost:4000 with PostgreSQL to use nationwide discovery.`
            : 'Unable to load Automatic Exam Discovery data.',
      });
    } finally {
      setLoading(false);
    }
  }, [statusFilter]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  async function openReview(queueItemId: string) {
    setBusy(true);
    try {
      const dossier = await adminApi.getDiscoveryExamReview(queueItemId);
      setActiveDossier(dossier);
      setReviewNotes(dossier.queueItem.reviewNotes ?? '');
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Unable to load examination review dossier.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handleRunDiscovery() {
    setBusy(true);
    setBanner(null);
    try {
      const res = await adminApi.runNationwideDiscovery(
        stateRunFilter.trim() ? { stateCode: stateRunFilter.trim().toUpperCase() } : {},
      );
      setBanner({
        tone: 'success',
        text: `Nationwide discovery executed: evaluated ${res.evaluated} sources, ran ${res.executed} due sources.`,
      });
      await loadAll();
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Discovery run failed.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handleStrictBulkApprove() {
    if (selectedIds.size === 0) return;
    setBusy(true);
    setBanner(null);
    try {
      const res = await adminApi.bulkApproveStrict({
        queueItemIds: Array.from(selectedIds),
        reviewNotes: 'Approved via strict verification criteria in Exam Discovery Console.',
      });
      const skipDetail =
        res.skipped.length > 0
          ? ` Skipped ${res.skippedCount}: ${res.skipped[0].reasons[0]}`
          : '';
      setBanner({
        tone: res.approvedCount > 0 ? 'success' : 'error',
        text: `Strict Bulk Approval complete: ${res.approvedCount} approved to VERIFIED.${skipDetail}`,
      });
      setSelectedIds(new Set());
      await loadAll();
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Strict bulk approval failed.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handleReviewDecision(decision: 'APPROVE' | 'REJECT' | 'REQUEST_CORRECTION') {
    if (!activeDossier) return;
    setBusy(true);
    try {
      await adminApi.submitVerificationDecision(activeDossier.queueItem.id, {
        decision,
        reviewNotes: reviewNotes || undefined,
      });
      setBanner({ tone: 'success', text: `Examination marked as ${decision}.` });
      await openReview(activeDossier.queueItem.id);
      await loadAll();
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Decision submission failed.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handlePublishExam() {
    if (!activeDossier?.extractedRecord) return;
    setBusy(true);
    try {
      const res = await adminApi.publishVerifiedExtractedRecord(activeDossier.extractedRecord.id, {
        comment: reviewNotes || 'Published from Exam Intelligence Discovery Console.',
      });
      setBanner({
        tone: 'success',
        text: `Published examination (Ref: ${res.referenceNumber}, Rev #${res.revisionNumber}).`,
      });
      await openReview(activeDossier.queueItem.id);
      await loadAll();
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Publishing failed. Approve to VERIFIED first.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handleUnpublishExam() {
    const linkedId = activeDossier?.extractedRecord?.linkedEntityId;
    if (!linkedId) return;
    setBusy(true);
    try {
      await adminApi.unpublishRecruitment(linkedId, {
        reason: reviewNotes || 'Unpublished by admin from Exam Discovery review.',
        targetState: 'WITHDRAWN',
      });
      setBanner({ tone: 'success', text: 'Examination unpublished safely and removed from live search.' });
      await loadAll();
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Unpublish failed.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handleSaveEvidenceCorrection(evidenceId: string) {
    if (!editValue.trim() || !activeDossier) return;
    setBusy(true);
    try {
      await adminApi.correctEvidenceField(evidenceId, {
        correctedValue: editValue.trim(),
        note: 'Corrected during Exam Discovery review.',
      });
      setEditingEvidenceId(null);
      setEditValue('');
      await openReview(activeDossier.queueItem.id);
      setBanner({ tone: 'success', text: 'Field corrected and logged in immutable revision history.' });
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Failed to save correction.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function handleAuthorityProposalDecision(id: string, decision: 'APPROVE' | 'REJECT') {
    setBusy(true);
    try {
      await adminApi.reviewProposedAuthority(id, { decision, createSource: decision === 'APPROVE' });
      setBanner({
        tone: 'success',
        text:
          decision === 'APPROVE'
            ? 'Authority approved, registered, and added to automated discovery sources.'
            : 'Proposed authority rejected.',
      });
      await loadAll();
    } catch (err: unknown) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : 'Authority proposal decision failed.',
      });
    } finally {
      setBusy(false);
    }
  }

  function toggleSelect(id: string) {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <p className="text-xs font-bold uppercase tracking-wider text-blue-700">
            Exam Intelligence → Automatic Exam Discovery
          </p>
          <h1 className="mt-1 text-2xl font-extrabold text-slate-900">
            Nationwide Exam Discovery &amp; Review Console
          </h1>
          <p className="mt-1 text-sm text-slate-600">
            Monitors official Central, State PSC, SSC, RRB, Banking, Defence, Police, Teaching,
            Forest, Health &amp; Technical portals across India.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <input
            value={stateRunFilter}
            onChange={(e) => setStateRunFilter(e.target.value)}
            placeholder="State (optional, e.g. CG)"
            className="w-40 rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs"
          />
          <button
            type="button"
            disabled={busy}
            onClick={() => {
              void handleRunDiscovery();
            }}
            className="rounded-xl bg-blue-600 px-4 py-2 text-xs font-bold text-white hover:bg-blue-700 disabled:opacity-50"
          >
            {busy ? 'Running…' : 'Run Discovery Now'}
          </button>
        </div>
      </div>

      {banner && (
        <div
          className={`rounded-xl border px-4 py-3 text-sm ${
            banner.tone === 'success'
              ? 'border-emerald-200 bg-emerald-50 text-emerald-900'
              : 'border-amber-200 bg-amber-50 text-amber-900'
          }`}
        >
          {banner.text}
        </div>
      )}

      {/* 12 Required Metrics */}
      {metrics && (
        <section className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4">
          <Kpi label="Total Discovered Exams" value={String(metrics.totalDiscoveredExaminations)} tone="blue" />
          <Kpi label="Newly Discovered (24h)" value={String(metrics.newlyDiscoveredExaminations)} tone="blue" />
          <Kpi label="Pending Verification" value={String(metrics.pendingVerification)} tone="amber" />
          <Kpi label="Verified Exams" value={String(metrics.verifiedExaminations)} tone="green" />
          <Kpi label="Published Exams" value={String(metrics.publishedExaminations)} tone="green" />
          <Kpi label="Updated Exams" value={String(metrics.updatedExaminations)} tone="amber" />
          <Kpi label="Duplicate Records Blocked" value={String(metrics.duplicateRecords)} tone="slate" />
          <Kpi label="Failed Source Checks (24h)" value={String(metrics.failedSourceChecks)} tone={metrics.failedSourceChecks > 0 ? 'red' : 'slate'} />
          <Kpi label="Authorities Monitored" value={String(metrics.authoritiesMonitored)} tone="blue" />
          <Kpi
            label="Last Discovery Time"
            value={metrics.lastDiscoveryTime ? new Date(metrics.lastDiscoveryTime).toLocaleString() : 'Not run yet'}
            tone="slate"
            compact
          />
          <Kpi
            label="Next Scheduled Discovery"
            value={metrics.nextScheduledDiscovery ? new Date(metrics.nextScheduledDiscovery).toLocaleString() : 'On demand'}
            tone="slate"
            compact
          />
          <Kpi label="Extraction Failures" value={String(metrics.extractionFailures)} tone={metrics.extractionFailures > 0 ? 'red' : 'slate'} />
        </section>
      )}

      {/* Proposed Unknown Authorities */}
      {proposals.length > 0 && (
        <section className="rounded-2xl border border-amber-200 bg-white p-5">
          <h2 className="text-base font-bold text-slate-900">
            Unknown Official Authorities Discovered ({proposals.length} awaiting approval)
          </h2>
          <div className="mt-3 divide-y divide-slate-100">
            {proposals.map((p) => (
              <div key={p.id} className="flex flex-wrap items-center justify-between gap-3 py-3 text-xs">
                <div>
                  <span className="rounded bg-blue-50 px-2 py-0.5 font-bold text-blue-700">
                    {p.proposedCode}
                  </span>{' '}
                  <strong className="text-slate-900">{p.proposedName}</strong>{' '}
                  <span className="text-slate-500">({p.stateCode} • {p.domain})</span>
                  {p.sampleNoticeTitle && (
                    <p className="mt-0.5 text-slate-500">Sample notice: {p.sampleNoticeTitle}</p>
                  )}
                </div>
                <div className="flex gap-2">
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => {
                      void handleAuthorityProposalDecision(p.id, 'APPROVE');
                    }}
                    className="rounded-lg bg-emerald-600 px-3 py-1.5 font-semibold text-white hover:bg-emerald-700"
                  >
                    Approve &amp; Monitor
                  </button>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => {
                      void handleAuthorityProposalDecision(p.id, 'REJECT');
                    }}
                    className="rounded-lg border border-red-200 px-3 py-1.5 font-semibold text-red-700 hover:bg-red-50"
                  >
                    Reject
                  </button>
                </div>
              </div>
            ))}
          </div>
        </section>
      )}

      {/* Discovered Exams Queue + Side-by-Side Review Panel */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        <section className="rounded-2xl border border-slate-200 bg-white p-5 lg:col-span-5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-base font-bold text-slate-900">
              Discovered Examinations ({exams.length})
            </h2>
            <select
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
              className="rounded-lg border border-slate-300 px-2.5 py-1 text-xs"
            >
              <option value="">All Statuses</option>
              <option value="DISCOVERED">Newly Discovered</option>
              <option value="EXTRACTED">Extracted</option>
              <option value="PENDING_REVIEW">Pending Verification</option>
              <option value="VERIFIED">Verified</option>
              <option value="PUBLISHED">Published</option>
              <option value="UPDATED">Updated</option>
            </select>
          </div>

          {selectedIds.size > 0 && (
            <div className="mt-3 flex items-center justify-between rounded-xl bg-blue-50 px-3 py-2 text-xs">
              <span className="font-semibold text-blue-900">
                {selectedIds.size} selected (Strict Bulk Criteria: confidence ≥ 0.85, 4+ evidence, no critical missing fields)
              </span>
              <button
                type="button"
                disabled={busy}
                onClick={() => {
                  void handleStrictBulkApprove();
                }}
                className="ml-2 shrink-0 rounded-lg bg-emerald-600 px-3 py-1.5 font-bold text-white hover:bg-emerald-700"
              >
                Strict Bulk Approve
              </button>
            </div>
          )}

          {loading ? (
            <p className="mt-4 text-sm text-slate-500">Loading discovered examinations…</p>
          ) : exams.length === 0 ? (
            <p className="mt-4 rounded-xl border border-dashed border-slate-200 p-6 text-center text-sm text-slate-500">
              No discovered examinations match this filter yet. Click <strong>Run Discovery Now</strong> to scan official sources.
            </p>
          ) : (
            <div className="mt-3 max-h-[560px] divide-y divide-slate-100 overflow-y-auto">
              {exams.map((row) => {
                const rec = row.extractedRecord;
                return (
                  <div
                    key={row.id}
                    className={`flex items-start gap-2.5 py-3 ${
                      activeDossier?.queueItem.id === row.id ? 'bg-blue-50/50' : ''
                    }`}
                  >
                    <input
                      type="checkbox"
                      checked={selectedIds.has(row.id)}
                      onChange={() => toggleSelect(row.id)}
                      className="mt-1"
                    />
                    <button
                      type="button"
                      onClick={() => {
                        void openReview(row.id);
                      }}
                      className="min-w-0 flex-1 text-left"
                    >
                      <div className="flex flex-wrap items-center gap-1.5">
                        <span className="rounded bg-blue-50 px-2 py-0.5 text-[10px] font-bold text-blue-700">
                          {rec?.authorityCode ?? row.entityType}
                        </span>
                        <span className="rounded bg-slate-100 px-2 py-0.5 text-[10px] font-semibold text-slate-700">
                          {row.status}
                        </span>
                        {rec && (
                          <span className="text-[10px] font-semibold text-emerald-700">
                            AI {Math.round(rec.overallConfidence * 100)}%
                          </span>
                        )}
                      </div>
                      <p className="mt-1 text-xs font-bold text-slate-900">
                        {rec?.title ?? `Entity ${row.entityId.slice(0, 8)}`}
                      </p>
                      <p className="text-[11px] text-slate-500">
                        Ref: {rec?.referenceNumber ?? 'Not announced'} • Evidence: {rec?._count?.evidence ?? 0}
                      </p>
                    </button>
                  </div>
                );
              })}
            </div>
          )}
        </section>

        {/* Detailed Examination Review Panel */}
        <section className="rounded-2xl border border-slate-200 bg-white p-5 lg:col-span-7">
          {!activeDossier ? (
            <div className="flex h-full min-h-[320px] items-center justify-center text-center text-sm text-slate-500">
              Select a discovered examination on the left to inspect extracted fields, original
              notification PDF, field-level evidence, version history, and publish/unpublish controls.
            </div>
          ) : (
            <div className="space-y-5">
              <div className="flex flex-wrap items-start justify-between gap-3 border-b border-slate-100 pb-4">
                <div>
                  <span className="rounded bg-blue-100 px-2 py-0.5 text-[11px] font-bold text-blue-800">
                    {activeDossier.queueItem.status}
                  </span>{' '}
                  {activeDossier.extractedRecord && (
                    <span className="rounded bg-emerald-100 px-2 py-0.5 text-[11px] font-bold text-emerald-800">
                      AI Confidence: {Math.round(activeDossier.extractedRecord.overallConfidence * 100)}%
                    </span>
                  )}
                  <h2 className="mt-2 text-lg font-bold text-slate-900">
                    {activeDossier.extractedRecord?.title ?? 'Examination Review'}
                  </h2>
                  <div className="mt-1 flex flex-wrap gap-3 text-xs font-semibold">
                    {activeDossier.extractedRecord?.sourceUrl && (
                      <a
                        href={activeDossier.extractedRecord.sourceUrl}
                        target="_blank"
                        rel="noreferrer"
                        className="text-blue-600 underline"
                      >
                        Official Source Link ↗
                      </a>
                    )}
                    {activeDossier.sourceDocument?.originalUrl && (
                      <a
                        href={activeDossier.sourceDocument.originalUrl}
                        target="_blank"
                        rel="noreferrer"
                        className="text-rose-700 underline"
                      >
                        Original Notification PDF ↗
                      </a>
                    )}
                  </div>
                </div>
              </div>

              {/* Action Controls */}
              <div className="space-y-2 rounded-xl bg-slate-50 p-3.5">
                <input
                  value={reviewNotes}
                  onChange={(e) => setReviewNotes(e.target.value)}
                  placeholder="Reviewer notes / unpublish reason (recorded in audit log)"
                  className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs"
                />
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => {
                      void handleReviewDecision('APPROVE');
                    }}
                    className="rounded-lg bg-emerald-600 px-3.5 py-2 text-xs font-bold text-white hover:bg-emerald-700"
                  >
                    Approve (VERIFIED)
                  </button>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => {
                      void handlePublishExam();
                    }}
                    className="rounded-lg bg-blue-600 px-3.5 py-2 text-xs font-bold text-white hover:bg-blue-700"
                  >
                    Publish Live
                  </button>
                  {activeDossier.extractedRecord?.linkedEntityId && (
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => {
                        void handleUnpublishExam();
                      }}
                      className="rounded-lg bg-amber-600 px-3.5 py-2 text-xs font-bold text-white hover:bg-amber-700"
                    >
                      Unpublish
                    </button>
                  )}
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => {
                      void handleReviewDecision('REJECT');
                    }}
                    className="rounded-lg border border-red-200 bg-white px-3.5 py-2 text-xs font-bold text-red-700 hover:bg-red-50"
                  >
                    Reject
                  </button>
                </div>
              </div>

              {/* Field Evidence with Inline Edit */}
              <div>
                <h3 className="text-sm font-bold text-slate-900">
                  Extracted Fields &amp; Source Evidence ({activeDossier.evidence.length})
                </h3>
                <div className="mt-2 max-h-72 divide-y divide-slate-100 overflow-y-auto rounded-xl border border-slate-200">
                  {activeDossier.evidence.map((ev) => (
                    <div key={ev.id} className="p-3 text-xs">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <span className="font-bold text-slate-800">{ev.fieldName}</span>
                        <span className="text-[11px] text-slate-500">
                          Page {ev.pageNumber ?? 'N/A'} • {ev.extractionMethod} •{' '}
                          {Math.round(ev.confidenceScore * 100)}%
                        </span>
                      </div>
                      <p className="mt-1 font-semibold text-blue-800">
                        {ev.correctedValue || ev.originalValue || 'Not announced'}
                      </p>
                      {ev.supportingText && (
                        <p className="mt-1 rounded bg-slate-50 p-2 font-mono text-[11px] text-slate-600">
                          “{ev.supportingText}”
                        </p>
                      )}
                      {editingEvidenceId === ev.id ? (
                        <div className="mt-2 flex gap-2">
                          <input
                            value={editValue}
                            onChange={(e) => setEditValue(e.target.value)}
                            className="flex-1 rounded border border-slate-300 px-2 py-1 text-xs"
                          />
                          <button
                            type="button"
                            onClick={() => {
                              void handleSaveEvidenceCorrection(ev.id);
                            }}
                            className="rounded bg-blue-600 px-2.5 py-1 font-semibold text-white"
                          >
                            Save
                          </button>
                          <button
                            type="button"
                            onClick={() => setEditingEvidenceId(null)}
                            className="rounded border px-2 py-1"
                          >
                            Cancel
                          </button>
                        </div>
                      ) : (
                        <button
                          type="button"
                          onClick={() => {
                            setEditingEvidenceId(ev.id);
                            setEditValue(ev.correctedValue || ev.originalValue || '');
                          }}
                          className="mt-1.5 font-semibold text-blue-600 hover:underline"
                        >
                          Edit field
                        </button>
                      )}
                    </div>
                  ))}
                </div>
              </div>

              {/* Previous & Current Revisions */}
              <div>
                <h3 className="text-sm font-bold text-slate-900">
                  Version &amp; Revision History ({activeDossier.revisions.length})
                </h3>
                {activeDossier.revisions.length === 0 ? (
                  <p className="mt-1 text-xs text-slate-500">Initial version (no prior revisions).</p>
                ) : (
                  <ul className="mt-2 space-y-2 text-xs">
                    {activeDossier.revisions.map((rev) => (
                      <li key={rev.id} className="rounded-lg border border-slate-200 bg-slate-50 p-2.5">
                        <div className="flex justify-between font-semibold text-slate-700">
                          <span>Revision #{rev.revision}</span>
                          <span>{new Date(rev.createdAt).toLocaleString()}</span>
                        </div>
                        <pre className="mt-1 max-h-28 overflow-auto font-mono text-[10px] text-slate-600">
                          {JSON.stringify(rev.diffJson, null, 2)}
                        </pre>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            </div>
          )}
        </section>
      </div>
    </div>
  );
}

function Kpi({
  label,
  value,
  tone,
  compact = false,
}: {
  label: string;
  value: string;
  tone: 'blue' | 'green' | 'amber' | 'red' | 'slate';
  compact?: boolean;
}) {
  const colors = {
    blue: 'text-blue-700',
    green: 'text-emerald-700',
    amber: 'text-amber-700',
    red: 'text-red-700',
    slate: 'text-slate-900',
  };
  return (
    <div className="rounded-xl border border-slate-200 bg-white p-4">
      <p className="text-[11px] font-semibold text-slate-500">{label}</p>
      <p className={`mt-1 font-extrabold ${colors[tone]} ${compact ? 'text-xs' : 'text-2xl'}`}>
        {value}
      </p>
    </div>
  );
}
