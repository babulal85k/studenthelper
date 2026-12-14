'use client';

import { useEffect, useState, type FormEvent } from 'react';
import type {
  AutoFetchedExamDetails,
  DiscoveredExamItem,
  OfficialPortalPreset,
  PortalScanReport,
} from '@/lib/server/exam-auto-fetcher';

type FetchMethod = 'scan' | 'url' | 'pdf';

interface AutoFetchPanelProps {
  existingUrls: Set<string>;
  onPublishExtracted: (
    details: AutoFetchedExamDetails,
    mode: 'AUTO' | 'RECRUITMENT' | 'NOTICE',
  ) => Promise<void>;
  onLoadIntoForm: (details: AutoFetchedExamDetails) => void;
  onQuickAddNotice: (item: DiscoveredExamItem) => Promise<void>;
}

export function AutoFetchPanel({
  existingUrls,
  onPublishExtracted,
  onLoadIntoForm,
  onQuickAddNotice,
}: AutoFetchPanelProps) {
  const [method, setMethod] = useState<FetchMethod>('scan');

  // Single URL / PDF / Text state
  const [singleUrl, setSingleUrl] = useState('');
  const [rawText, setRawText] = useState('');
  const [pdfFile, setPdfFile] = useState<File | null>(null);
  const [fetchingSingle, setFetchingSingle] = useState(false);
  const [singleError, setSingleError] = useState<string | null>(null);
  const [preview, setPreview] = useState<AutoFetchedExamDetails | null>(null);
  const [publishingPreview, setPublishingPreview] = useState(false);

  // Portal scanner state
  const [portals, setPortals] = useState<OfficialPortalPreset[]>([]);
  const [selectedPortals, setSelectedPortals] = useState<string[]>(['cgpsc', 'cgpsc-notices']);
  const [customPortalUrl, setCustomPortalUrl] = useState('');
  const [scanning, setScanning] = useState(false);
  const [scanError, setScanError] = useState<string | null>(null);
  const [reports, setReports] = useState<PortalScanReport[]>([]);
  const [discovered, setDiscovered] = useState<DiscoveredExamItem[]>([]);
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [busyItemId, setBusyItemId] = useState<string | null>(null);
  const [batchProgress, setBatchProgress] = useState<string | null>(null);
  const [addedUrls, setAddedUrls] = useState<Set<string>>(new Set());

  useEffect(() => {
    fetch('/api/auto-fetch/portals')
      .then((r) => r.json())
      .then((data: { portals?: OfficialPortalPreset[] }) => {
        if (data.portals) setPortals(data.portals);
      })
      .catch(() => {
        // ignore initial load error
      });
  }, []);

  async function requestExamExtract(
    url: string,
    fallbackTitle?: string,
    fallbackAuthorityCode?: string,
  ): Promise<AutoFetchedExamDetails> {
    const res = await fetch('/api/auto-fetch/exam', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ url, fallbackTitle, fallbackAuthorityCode }),
    });
    const payload = (await res.json()) as AutoFetchedExamDetails & { error?: string };
    if (!res.ok) throw new Error(payload.error || `Could not read link (HTTP ${res.status}).`);
    return payload;
  }

  async function handleUrlFetch(e: FormEvent, addImmediately: boolean) {
    e.preventDefault();
    if (!singleUrl.trim()) return;
    setFetchingSingle(true);
    setSingleError(null);
    setPreview(null);
    try {
      const details = await requestExamExtract(singleUrl.trim());
      if (addImmediately) {
        await onPublishExtracted(details, 'AUTO');
        setAddedUrls((prev) => new Set(prev).add(details.sourceUrl));
        setSingleUrl('');
      } else {
        setPreview(details);
      }
    } catch (err: unknown) {
      setSingleError(
        err instanceof Error
          ? err.message
          : 'Could not read that website. Try the "Upload PDF or Paste Text" option instead.',
      );
    } finally {
      setFetchingSingle(false);
    }
  }

  async function handlePdfOrTextExtract(e: FormEvent, addImmediately: boolean) {
    e.preventDefault();
    if (!pdfFile && !rawText.trim()) return;
    setFetchingSingle(true);
    setSingleError(null);
    setPreview(null);
    try {
      let details: AutoFetchedExamDetails;
      if (pdfFile) {
        const fd = new FormData();
        fd.append('file', pdfFile);
        if (singleUrl.trim()) fd.append('sourceUrl', singleUrl.trim());
        if (rawText.trim()) fd.append('rawText', rawText.trim());
        const res = await fetch('/api/auto-fetch/exam', { method: 'POST', body: fd });
        const payload = (await res.json()) as AutoFetchedExamDetails & { error?: string };
        if (!res.ok) throw new Error(payload.error || `HTTP ${res.status}`);
        details = payload;
      } else {
        const res = await fetch('/api/auto-fetch/exam', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ url: singleUrl.trim() || undefined, rawText: rawText.trim() }),
        });
        const payload = (await res.json()) as AutoFetchedExamDetails & { error?: string };
        if (!res.ok) throw new Error(payload.error || `HTTP ${res.status}`);
        details = payload;
      }

      if (addImmediately) {
        await onPublishExtracted(details, 'AUTO');
        setAddedUrls((prev) => new Set(prev).add(details.sourceUrl));
        setPdfFile(null);
        setRawText('');
        setSingleUrl('');
      } else {
        setPreview(details);
      }
    } catch (err: unknown) {
      setSingleError(err instanceof Error ? err.message : 'Could not extract exam details.');
    } finally {
      setFetchingSingle(false);
    }
  }

  async function handlePublishPreview(mode: 'RECRUITMENT' | 'NOTICE') {
    if (!preview) return;
    setPublishingPreview(true);
    setSingleError(null);
    try {
      await onPublishExtracted(preview, mode);
      setAddedUrls((prev) => new Set(prev).add(preview.sourceUrl));
      setPreview(null);
      setSingleUrl('');
      setRawText('');
      setPdfFile(null);
    } catch (err: unknown) {
      setSingleError(err instanceof Error ? err.message : 'Could not save to app.');
    } finally {
      setPublishingPreview(false);
    }
  }

  async function handleScanPortals(scanAll: boolean) {
    setScanning(true);
    setScanError(null);
    setSelectedIds(new Set());
    try {
      const body = customPortalUrl.trim()
        ? { customUrl: customPortalUrl.trim() }
        : scanAll
          ? {}
          : { portalIds: selectedPortals };

      const res = await fetch('/api/auto-fetch/portals', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
      });
      const payload = (await res.json()) as {
        items?: DiscoveredExamItem[];
        reports?: PortalScanReport[];
        error?: string;
      };
      if (!res.ok) throw new Error(payload.error || `HTTP ${res.status}`);
      setDiscovered(payload.items ?? []);
      setReports(payload.reports ?? []);
    } catch (err: unknown) {
      setScanError(err instanceof Error ? err.message : 'Could not scan portals right now.');
    } finally {
      setScanning(false);
    }
  }

  async function handleAutoFetchAndAddDiscovered(item: DiscoveredExamItem) {
    setBusyItemId(item.id);
    setScanError(null);
    try {
      const details = await requestExamExtract(item.url, item.title, item.authorityCode);
      await onPublishExtracted(details, item.isRecruitmentCandidate ? 'RECRUITMENT' : 'AUTO');
      setAddedUrls((prev) => new Set(prev).add(item.url));
    } catch {
      try {
        await onQuickAddNotice(item);
        setAddedUrls((prev) => new Set(prev).add(item.url));
      } catch (innerErr: unknown) {
        setScanError(
          innerErr instanceof Error ? innerErr.message : `Could not add "${item.title}".`,
        );
      }
    } finally {
      setBusyItemId(null);
    }
  }

  async function handleBatchAutoAdd() {
    const targets = discovered.filter((d) => selectedIds.has(d.id));
    if (targets.length === 0) return;
    setScanError(null);
    let done = 0;
    for (const item of targets) {
      setBatchProgress(`Adding ${done + 1} of ${targets.length} exams…`);
      await handleAutoFetchAndAddDiscovered(item);
      done++;
    }
    setBatchProgress(null);
    setSelectedIds(new Set());
  }

  function togglePortal(id: string) {
    setSelectedPortals((prev) =>
      prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id],
    );
  }

  function toggleSelectItem(id: string) {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  return (
    <div className="space-y-6">
      {/* Friendly 3-Option Selector */}
      <div>
        <h2 className="text-base font-bold text-slate-900">
          Choose how you want to fetch an exam:
        </h2>
        <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-3">
          <MethodCard
            active={method === 'scan'}
            step="Option 1"
            title="Find Latest Exams"
            desc="Scan official government websites (like CGPSC, SSC, UPSC) and add exams in one click."
            onClick={() => {
              setMethod('scan');
              setSingleError(null);
            }}
          />
          <MethodCard
            active={method === 'url'}
            step="Option 2"
            title="Paste an Exam Link"
            desc="Have a link to an exam page or PDF? Paste it to auto-fill all details."
            onClick={() => {
              setMethod('url');
              setSingleError(null);
            }}
          />
          <MethodCard
            active={method === 'pdf'}
            step="Option 3"
            title="Upload PDF or Paste Text"
            desc="Works for every exam even if a website blocks automatic scanning."
            onClick={() => {
              setMethod('pdf');
              setSingleError(null);
            }}
          />
        </div>
      </div>

      {/* OPTION 1: SCAN OFFICIAL WEBSITES */}
      {method === 'scan' && (
        <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-xs">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <span className="rounded-full bg-blue-50 px-2.5 py-1 text-xs font-bold text-blue-700">
                Step 1: Pick Exam Boards
              </span>
              <h3 className="mt-2 text-lg font-bold text-slate-900">
                Find Latest Official Exam Notifications
              </h3>
              <p className="mt-0.5 text-sm text-slate-600">
                Select one or more exam boards below, then click <strong>Find Exams</strong>.
              </p>
            </div>
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                disabled={scanning || (selectedPortals.length === 0 && !customPortalUrl.trim())}
                onClick={() => {
                  void handleScanPortals(false);
                }}
                className="rounded-xl bg-blue-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-blue-700 disabled:opacity-50"
              >
                {scanning ? 'Searching websites…' : 'Find Exams'}
              </button>
              <button
                type="button"
                disabled={scanning}
                onClick={() => {
                  void handleScanPortals(true);
                }}
                className="rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-700 hover:bg-slate-50 disabled:opacity-50"
              >
                Scan All Boards
              </button>
            </div>
          </div>

          <div className="mt-4 flex flex-wrap gap-2">
            {portals.map((p) => {
              const active = selectedPortals.includes(p.id);
              return (
                <button
                  key={p.id}
                  type="button"
                  onClick={() => togglePortal(p.id)}
                  className={`rounded-full border px-3.5 py-1.5 text-xs font-semibold transition ${
                    active
                      ? 'border-blue-600 bg-blue-600 text-white'
                      : 'border-slate-200 bg-slate-50 text-slate-700 hover:border-blue-300'
                  }`}
                >
                  {p.authorityCode}
                  {p.id === 'cgpsc-notices' ? ' Notices' : ''} ({p.stateCode})
                </button>
              );
            })}
          </div>

          <div className="mt-4">
            <label className="block text-xs font-semibold text-slate-600">
              Or enter any other official exam website URL (optional)
            </label>
            <div className="mt-1.5 flex gap-2">
              <input
                type="url"
                value={customPortalUrl}
                onChange={(e) => setCustomPortalUrl(e.target.value)}
                placeholder="e.g. https://psc.cg.gov.in/Advertisement.php"
                className="flex-1 rounded-xl border border-slate-300 px-3.5 py-2 text-sm text-slate-900 outline-none focus:border-blue-600"
              />
              {customPortalUrl && (
                <button
                  type="button"
                  onClick={() => setCustomPortalUrl('')}
                  className="rounded-xl border border-slate-200 px-3 py-2 text-xs font-semibold text-slate-600 hover:bg-slate-50"
                >
                  Clear
                </button>
              )}
            </div>
          </div>

          {scanError && (
            <div className="mt-4 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
              {scanError}
            </div>
          )}

          {reports.length > 0 && (
            <div className="mt-4 space-y-2">
              <div className="flex flex-wrap gap-2">
                {reports.map((r) => (
                  <span
                    key={`${r.portalId}-${r.url}`}
                    className={`rounded-lg border px-3 py-1.5 text-xs font-semibold ${
                      r.status === 'SUCCESS'
                        ? 'border-emerald-200 bg-emerald-50 text-emerald-800'
                        : 'border-amber-200 bg-amber-50 text-amber-800'
                    }`}
                  >
                    {r.authorityCode}:{' '}
                    {r.status === 'SUCCESS'
                      ? `${r.itemsFound} exams found`
                      : 'Site blocks auto-scan — use Option 3 (Upload PDF)'}
                  </span>
                ))}
              </div>
            </div>
          )}

          {discovered.length > 0 && (
            <div className="mt-6">
              <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-slate-100 px-4 py-3">
                <div className="flex items-center gap-3 text-sm">
                  <span className="font-bold text-slate-800">
                    Step 2: Pick exams to add ({discovered.length} found)
                  </span>
                  <button
                    type="button"
                    onClick={() =>
                      setSelectedIds(
                        selectedIds.size === discovered.length
                          ? new Set()
                          : new Set(discovered.map((d) => d.id)),
                      )
                    }
                    className="text-xs font-semibold text-blue-700 hover:underline"
                  >
                    {selectedIds.size === discovered.length ? 'Clear selection' : 'Select all'}
                  </button>
                </div>

                {selectedIds.size > 0 && (
                  <button
                    type="button"
                    disabled={Boolean(batchProgress)}
                    onClick={() => {
                      void handleBatchAutoAdd();
                    }}
                    className="rounded-xl bg-emerald-600 px-4 py-2 text-xs font-bold text-white hover:bg-emerald-700 disabled:opacity-50"
                  >
                    {batchProgress ?? `Add Selected to App (${selectedIds.size})`}
                  </button>
                )}
              </div>

              <div className="mt-3 max-h-[460px] divide-y divide-slate-100 overflow-y-auto rounded-xl border border-slate-200">
                {discovered.map((item) => {
                  const alreadyAdded = existingUrls.has(item.url) || addedUrls.has(item.url);
                  const isBusy = busyItemId === item.id;
                  return (
                    <div
                      key={item.id}
                      className="flex flex-wrap items-center justify-between gap-3 px-4 py-3.5 hover:bg-slate-50"
                    >
                      <label className="flex min-w-0 flex-1 cursor-pointer items-start gap-3">
                        <input
                          type="checkbox"
                          checked={selectedIds.has(item.id)}
                          onChange={() => toggleSelectItem(item.id)}
                          className="mt-1 h-4 w-4 rounded border-slate-300"
                        />
                        <div className="min-w-0 flex-1">
                          <div className="flex flex-wrap items-center gap-1.5">
                            <span className="rounded bg-blue-50 px-2 py-0.5 text-[11px] font-bold text-blue-700">
                              {item.authorityCode}
                            </span>
                            <span className="rounded bg-slate-100 px-2 py-0.5 text-[11px] font-semibold text-slate-700">
                              {friendlyNoticeType(item.noticeType)}
                            </span>
                            {item.isPdf && (
                              <span className="rounded bg-rose-50 px-1.5 py-0.5 text-[10px] font-bold text-rose-700">
                                PDF
                              </span>
                            )}
                            {alreadyAdded && (
                              <span className="rounded bg-emerald-100 px-2 py-0.5 text-[11px] font-bold text-emerald-800">
                                ✓ Added to App
                              </span>
                            )}
                          </div>
                          <p className="mt-1 text-sm font-semibold text-slate-900">{item.title}</p>
                          <a
                            href={item.url}
                            target="_blank"
                            rel="noreferrer"
                            onClick={(e) => e.stopPropagation()}
                            className="mt-0.5 inline-block text-xs text-blue-600 hover:underline"
                          >
                            View official link ↗
                          </a>
                        </div>
                      </label>

                      <button
                        type="button"
                        disabled={isBusy || Boolean(batchProgress)}
                        onClick={() => {
                          void handleAutoFetchAndAddDiscovered(item);
                        }}
                        className="shrink-0 rounded-xl bg-blue-600 px-4 py-2 text-xs font-bold text-white hover:bg-blue-700 disabled:opacity-50"
                      >
                        {isBusy ? 'Fetching & Adding…' : alreadyAdded ? 'Add Again' : 'Auto-Fetch & Add'}
                      </button>
                    </div>
                  );
                })}
              </div>
            </div>
          )}
        </section>
      )}

      {/* OPTION 2: PASTE AN EXAM LINK */}
      {method === 'url' && (
        <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-xs">
          <span className="rounded-full bg-blue-50 px-2.5 py-1 text-xs font-bold text-blue-700">
            Step 1: Paste Official Exam Link
          </span>
          <h3 className="mt-2 text-lg font-bold text-slate-900">
            Auto-Fetch from Any Official Exam Page or PDF Link
          </h3>
          <p className="mt-1 text-sm text-slate-600">
            Paste the link below. We automatically read the exam name, vacancies, dates,
            qualification, age limit, fee, and salary.
          </p>

          <form
            onSubmit={(e) => {
              void handleUrlFetch(e, false);
            }}
            className="mt-4 space-y-3"
          >
            <input
              type="url"
              required
              value={singleUrl}
              onChange={(e) => setSingleUrl(e.target.value)}
              placeholder="Paste link here, e.g. https://psc.cg.gov.in/pdf/ADVERTISEMENT/..."
              className="w-full rounded-xl border border-slate-300 px-4 py-3 text-sm text-slate-900 outline-none focus:border-blue-600 focus:ring-2 focus:ring-blue-100"
            />
            <div className="flex flex-wrap gap-2">
              <button
                type="submit"
                disabled={fetchingSingle || !singleUrl.trim()}
                className="rounded-xl bg-blue-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-blue-700 disabled:opacity-50"
              >
                {fetchingSingle ? 'Reading exam details…' : 'Fetch & Preview Details'}
              </button>
              <button
                type="button"
                disabled={fetchingSingle || !singleUrl.trim()}
                onClick={(e) => {
                  void handleUrlFetch(e, true);
                }}
                className="rounded-xl bg-emerald-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-emerald-700 disabled:opacity-50"
              >
                {fetchingSingle ? 'Adding…' : 'Fetch & Add Directly to App'}
              </button>
            </div>
          </form>

          {singleError && (
            <div className="mt-4 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
              <p>{singleError}</p>
              <button
                type="button"
                onClick={() => {
                  setMethod('pdf');
                  setSingleError(null);
                }}
                className="mt-2 text-xs font-bold text-blue-700 underline"
              >
                Switch to Option 3 (Upload PDF or Paste Text) →
              </button>
            </div>
          )}
        </section>
      )}

      {/* OPTION 3: UPLOAD PDF OR PASTE TEXT */}
      {method === 'pdf' && (
        <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-xs">
          <span className="rounded-full bg-blue-50 px-2.5 py-1 text-xs font-bold text-blue-700">
            Works for 100% of Government Exams
          </span>
          <h3 className="mt-2 text-lg font-bold text-slate-900">
            Upload Official Notification PDF or Paste Exam Text
          </h3>
          <p className="mt-1 text-sm text-slate-600">
            Upload a downloaded notification PDF (or copy-paste the exam text) and we will
            automatically pull out dates, vacancies, age limit, qualification, fees, and salary.
          </p>

          <form
            onSubmit={(e) => {
              void handlePdfOrTextExtract(e, false);
            }}
            className="mt-4 space-y-4"
          >
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <div className="rounded-xl border-2 border-dashed border-slate-300 bg-slate-50 p-4">
                <label className="block text-sm font-bold text-slate-800">
                  A. Upload Notification PDF
                </label>
                <p className="mt-0.5 text-xs text-slate-500">Max 15 MB (.pdf file)</p>
                <input
                  type="file"
                  accept="application/pdf,.pdf"
                  onChange={(e) => setPdfFile(e.target.files?.[0] ?? null)}
                  className="mt-3 block w-full text-xs text-slate-600 file:mr-3 file:rounded-lg file:border-0 file:bg-blue-600 file:px-3.5 py-2 file:text-xs file:font-semibold file:text-white hover:file:bg-blue-700"
                />
                {pdfFile && (
                  <p className="mt-2 text-xs font-semibold text-emerald-700">
                    ✓ Ready: {pdfFile.name}
                  </p>
                )}
              </div>

              <div className="rounded-xl border border-slate-200 bg-slate-50 p-4">
                <label className="block text-sm font-bold text-slate-800">
                  B. Or Paste Exam Notification Text
                </label>
                <textarea
                  rows={4}
                  value={rawText}
                  onChange={(e) => setRawText(e.target.value)}
                  placeholder="Paste text from any official exam notification here..."
                  className="mt-2 w-full rounded-lg border border-slate-300 bg-white p-2.5 text-xs text-slate-900 outline-none focus:border-blue-600"
                />
              </div>
            </div>

            <div>
              <label className="block text-xs font-semibold text-slate-600">
                Official Website Link (optional — shown to students as Apply/Source link)
              </label>
              <input
                type="url"
                value={singleUrl}
                onChange={(e) => setSingleUrl(e.target.value)}
                placeholder="https://ssc.gov.in or https://upsc.gov.in"
                className="mt-1.5 w-full rounded-xl border border-slate-300 px-3.5 py-2.5 text-sm text-slate-900 outline-none focus:border-blue-600"
              />
            </div>

            <div className="flex flex-wrap gap-2">
              <button
                type="submit"
                disabled={fetchingSingle || (!pdfFile && !rawText.trim())}
                className="rounded-xl bg-blue-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-blue-700 disabled:opacity-50"
              >
                {fetchingSingle ? 'Extracting details…' : 'Extract & Preview Details'}
              </button>
              <button
                type="button"
                disabled={fetchingSingle || (!pdfFile && !rawText.trim())}
                onClick={(e) => {
                  void handlePdfOrTextExtract(e, true);
                }}
                className="rounded-xl bg-emerald-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-emerald-700 disabled:opacity-50"
              >
                {fetchingSingle ? 'Adding…' : 'Extract & Add Directly to App'}
              </button>
            </div>
          </form>

          {singleError && (
            <div className="mt-4 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
              {singleError}
            </div>
          )}
        </section>
      )}

      {/* PREVIEW CARD (SHOWN FOR OPTIONS 2 & 3 BEFORE PUBLISHING) */}
      {preview && (
        <section className="rounded-2xl border-2 border-emerald-300 bg-emerald-50/40 p-6">
          <div className="flex flex-wrap items-start justify-between gap-4">
            <div>
              <span className="rounded-full bg-emerald-600 px-3 py-1 text-xs font-bold text-white">
                Step 2: Review Extracted Details &amp; Add to App
              </span>
              <h3 className="mt-3 text-lg font-bold text-slate-900">{preview.title}</h3>
              <p className="mt-0.5 text-sm text-slate-600">
                {preview.authorityName} ({preview.authorityCode}) • Advt/Ref:{' '}
                <strong>{preview.referenceNumber}</strong>
              </p>
            </div>

            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                disabled={publishingPreview}
                onClick={() => {
                  void handlePublishPreview('RECRUITMENT');
                }}
                className="rounded-xl bg-emerald-600 px-4 py-2.5 text-sm font-bold text-white hover:bg-emerald-700 disabled:opacity-50"
              >
                {publishingPreview ? 'Saving…' : '✓ Add as Exam / Vacancy'}
              </button>
              <button
                type="button"
                disabled={publishingPreview}
                onClick={() => {
                  void handlePublishPreview('NOTICE');
                }}
                className="rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50"
              >
                Add as Admit Card / Result
              </button>
              <button
                type="button"
                onClick={() => onLoadIntoForm(preview)}
                className="rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-700 hover:bg-slate-50"
              >
                Edit Details First
              </button>
            </div>
          </div>

          <div className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4">
            <DetailBox
              label="Total Vacancies"
              value={preview.vacancyCount ? `${preview.vacancyCount} posts` : null}
            />
            <DetailBox label="Apply Starts" value={preview.openingDateIso} />
            <DetailBox label="Last Date to Apply" value={preview.closingDateIso} />
            <DetailBox label="Exam Date" value={preview.examDateIso} />
            <DetailBox label="Age Limit" value={preview.ageLimitSummary} />
            <DetailBox label="Qualification" value={preview.qualificationSummary} />
            <DetailBox label="Application Fee" value={preview.applicationFeeSummary} />
            <DetailBox label="Salary" value={preview.salarySummary} />
          </div>

          {preview.warnings.length > 0 && (
            <div className="mt-4 rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-xs text-amber-900">
              {preview.warnings.join(' ')}
            </div>
          )}
        </section>
      )}
    </div>
  );
}

function MethodCard({
  active,
  step,
  title,
  desc,
  onClick,
}: {
  active: boolean;
  step: string;
  title: string;
  desc: string;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={`rounded-2xl border-2 p-4 text-left transition ${
        active
          ? 'border-blue-600 bg-blue-50/70 shadow-xs'
          : 'border-slate-200 bg-white hover:border-blue-300'
      }`}
    >
      <span
        className={`inline-block rounded-full px-2.5 py-0.5 text-[11px] font-bold ${
          active ? 'bg-blue-600 text-white' : 'bg-slate-100 text-slate-600'
        }`}
      >
        {step}
      </span>
      <p className="mt-2 text-base font-bold text-slate-900">{title}</p>
      <p className="mt-1 text-xs leading-relaxed text-slate-600">{desc}</p>
    </button>
  );
}

function DetailBox({ label, value }: { label: string; value: string | null }) {
  return (
    <div className="rounded-xl border border-slate-200 bg-white px-3.5 py-2.5">
      <span className="block text-[11px] font-semibold text-slate-500">{label}</span>
      <span
        className={`mt-0.5 block truncate text-sm font-semibold ${
          value ? 'text-slate-900' : 'text-slate-400'
        }`}
      >
        {value || 'Not found'}
      </span>
    </div>
  );
}

function friendlyNoticeType(raw: string): string {
  const map: Record<string, string> = {
    VACANCY_NEWS: 'Exam / Vacancy',
    ADMIT_CARD: 'Admit Card',
    RESULT: 'Result',
    ANSWER_KEY: 'Answer Key',
    MERIT_LIST: 'Merit List',
    CUTOFF: 'Cut-off',
    EXAM_SCHEDULE: 'Exam Schedule',
    DOCUMENT_VERIFICATION: 'Document Verification',
    CANCELLATION: 'Update / Corrigendum',
    ANNOUNCEMENT: 'Notice',
  };
  return map[raw] ?? raw;
}
