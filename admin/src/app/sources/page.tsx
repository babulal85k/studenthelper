'use client';

import { useEffect, useState } from 'react';
import {
  adminApi,
  type AdminAuthorityDto,
  type AdminSourceDto,
  type CollectorTypeValue,
  type SourceAdapterDto,
} from '@/lib/admin-api';

const COLLECTOR_TYPES: CollectorTypeValue[] = [
  'OFFICIAL_API',
  'RSS',
  'AUTHORIZED_WEBSITE_MONITOR',
  'MANUAL_UPLOAD',
  'AUTHORIZED_DOCUMENT_FEED',
];

const SOURCE_CATEGORIES = ['CENTRAL', 'CHHATTISGARH', 'MADHYA_PRADESH', 'OTHER_STATE', 'NEWS'];

export default function SourceRegistryPage() {
  const [sources, setSources] = useState<AdminSourceDto[]>([]);
  const [authorities, setAuthorities] = useState<AdminAuthorityDto[]>([]);
  const [adapters, setAdapters] = useState<SourceAdapterDto[]>([]);
  const [stateFilter, setStateFilter] = useState('');
  const [categoryFilter, setCategoryFilter] = useState('');
  const [healthFilter, setHealthFilter] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [message, setMessage] = useState<string | null>(null);

  // Registration form state
  const [authorityCode, setAuthorityCode] = useState('SSC');
  const [sourceName, setSourceName] = useState('');
  const [stateCode, setStateCode] = useState('IN');
  const [sourceCategory, setSourceCategory] = useState('CENTRAL');
  const [adapterType, setAdapterType] = useState('SSC_OFFICIAL');
  const [collectorType, setCollectorType] = useState<CollectorTypeValue>('AUTHORIZED_WEBSITE_MONITOR');
  const [endpointUrl, setEndpointUrl] = useState('');
  const [intervalMinutes, setIntervalMinutes] = useState(30);
  const [accessPolicy, setAccessPolicy] = useState('PUBLIC_OFFICIAL_HTTPS_NO_BYPASS');

  async function load() {
    try {
      const [srcList, authList, adapterList] = await Promise.all([
        adminApi.listSources({
          state: stateFilter || undefined,
          category: categoryFilter || undefined,
          healthStatus: healthFilter || undefined,
        }),
        adminApi.listAuthorities().catch(() => [] as AdminAuthorityDto[]),
        adminApi.listSourceAdapters().catch(() => [] as SourceAdapterDto[]),
      ]);
      setSources(srcList);
      setAuthorities(authList);
      setAdapters(adapterList);
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load Government Source Registry.');
    }
  }

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [stateFilter, categoryFilter, healthFilter]);

  async function handleRegister(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setMessage(null);
    try {
      const created = await adminApi.registerSource({
        authorityCode,
        sourceName: sourceName.trim() || undefined,
        stateCode,
        sourceCategory,
        adapterType,
        collectorType,
        endpointUrl: endpointUrl.trim(),
        collectionIntervalMinutes: intervalMinutes,
        accessPolicy: accessPolicy.trim(),
        isActive: true,
      });
      setMessage(`Registered official source '${created.sourceName}' (${created.authority.code}).`);
      setSourceName('');
      setEndpointUrl('');
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to register source.');
    }
  }

  async function handleToggleActive(src: AdminSourceDto) {
    setError(null);
    setMessage(null);
    try {
      await adminApi.updateSource(src.id, { isActive: !src.isActive });
      setMessage(`${src.sourceName || src.authority.code} ${src.isActive ? 'disabled' : 'enabled'}.`);
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to update source status.');
    }
  }

  async function handleIngest(id: string) {
    setError(null);
    setMessage(null);
    try {
      const res = await adminApi.triggerSourceIngest(id);
      if (res.notModified) {
        setMessage(`Source unchanged (304 Not Modified) — skipped re-download.`);
      } else if (res.status === 'SKIPPED_LOCKED') {
        setMessage(`Skipped: another collector job is already running for this source.`);
      } else if (res.errorMessage) {
        setError(`${res.status}: ${res.errorMessage}`);
      } else {
        setMessage(
          `Collected ${res.itemsFetched} item(s): ${res.newItemsCount} new queued as DISCOVERED, ${res.duplicateCount} duplicate(s), ${res.documentsDiscovered} PDF(s) found.`,
        );
      }
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Source ingestion failed.');
    }
  }

  async function handleDelete(src: AdminSourceDto) {
    setError(null);
    setMessage(null);
    try {
      await adminApi.deleteSource(src.id);
      setMessage(`Removed source '${src.sourceName || src.authority.code}'.`);
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to remove source.');
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Government Source Registry</h1>
        <p className="mt-1 text-sm text-slate-600">
          Register and configure official Central, Chhattisgarh, Madhya Pradesh, and State recruitment & news sources without modifying code. CAPTCHA/login bypass is strictly prohibited.
        </p>
      </div>

      {message && <p className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-900">{message}</p>}
      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      {/* Register new source dynamically */}
      <form
        onSubmit={handleRegister}
        className="space-y-4 rounded-xl border border-slate-200 bg-white p-5"
      >
        <h2 className="text-base font-semibold text-slate-900">Register Official Source</h2>
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
          <div>
            <label className="block text-xs font-medium text-slate-600">Authority</label>
            <select
              value={authorityCode}
              onChange={(e) => {
                const code = e.target.value;
                setAuthorityCode(code);
                const found = authorities.find((a) => a.code === code);
                if (found) setStateCode(found.stateCode);
              }}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            >
              {authorities.length > 0 ? (
                authorities.map((a) => (
                  <option key={a.code} value={a.code}>
                    {a.code} — {a.name} ({a.stateCode})
                  </option>
                ))
              ) : (
                <>
                  <option value="SSC">SSC</option>
                  <option value="UPSC">UPSC</option>
                  <option value="CGPSC">CGPSC</option>
                  <option value="CGVYAPAM">CGVYAPAM</option>
                  <option value="MPPSC">MPPSC</option>
                  <option value="MPESB">MPESB</option>
                </>
              )}
            </select>
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-600">Source Name</label>
            <input
              type="text"
              value={sourceName}
              onChange={(e) => setSourceName(e.target.value)}
              placeholder="e.g. CGPSC Recruitment Notifications"
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            />
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-600">Category</label>
            <select
              value={sourceCategory}
              onChange={(e) => setSourceCategory(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            >
              {SOURCE_CATEGORIES.map((c) => (
                <option key={c} value={c}>
                  {c}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-600">Collector Type</label>
            <select
              value={collectorType}
              onChange={(e) => setCollectorType(e.target.value as CollectorTypeValue)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            >
              {COLLECTOR_TYPES.map((ct) => (
                <option key={ct} value={ct}>
                  {ct}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-600">Adapter Key</label>
            <select
              value={adapterType}
              onChange={(e) => setAdapterType(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            >
              {adapters.length > 0 ? (
                adapters.map((ad) => (
                  <option key={ad.adapterKey} value={ad.adapterKey}>
                    {ad.adapterKey} — {ad.displayName}
                  </option>
                ))
              ) : (
                <>
                  <option value="SSC_OFFICIAL">SSC_OFFICIAL</option>
                  <option value="UPSC_OFFICIAL">UPSC_OFFICIAL</option>
                  <option value="RRB_OFFICIAL">RRB_OFFICIAL</option>
                  <option value="CG_VYAPAM_OFFICIAL">CG_VYAPAM_OFFICIAL</option>
                  <option value="CGPSC_OFFICIAL">CGPSC_OFFICIAL</option>
                  <option value="MPESB_OFFICIAL">MPESB_OFFICIAL</option>
                  <option value="MPPSC_OFFICIAL">MPPSC_OFFICIAL</option>
                  <option value="RSS_ATOM">RSS_ATOM</option>
                  <option value="OFFICIAL_API">OFFICIAL_API</option>
                  <option value="MANUAL_UPLOAD">MANUAL_UPLOAD</option>
                </>
              )}
            </select>
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-600">
              Collection Interval (mins)
            </label>
            <input
              type="number"
              min={15}
              max={1440}
              value={intervalMinutes}
              onChange={(e) => setIntervalMinutes(Number(e.target.value))}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            />
          </div>

          <div className="sm:col-span-2">
            <label className="block text-xs font-medium text-slate-600">Official HTTPS URL</label>
            <input
              type="url"
              required
              value={endpointUrl}
              onChange={(e) => setEndpointUrl(e.target.value)}
              placeholder="https://psc.cg.gov.in/htm/Advertisement.htm"
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            />
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-600">Access Policy</label>
            <input
              type="text"
              value={accessPolicy}
              onChange={(e) => setAccessPolicy(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
        </div>
        <button
          type="submit"
          className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-700"
        >
          Register Source
        </button>
      </form>

      {/* Filters */}
      <div className="flex flex-wrap items-center gap-3">
        <input
          type="text"
          placeholder="State code (e.g. CG, MP, IN)"
          value={stateFilter}
          onChange={(e) => setStateFilter(e.target.value.toUpperCase())}
          className="w-44 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs"
        />
        <select
          value={categoryFilter}
          onChange={(e) => setCategoryFilter(e.target.value)}
          className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs"
        >
          <option value="">All Categories</option>
          {SOURCE_CATEGORIES.map((c) => (
            <option key={c} value={c}>
              {c}
            </option>
          ))}
        </select>
        <select
          value={healthFilter}
          onChange={(e) => setHealthFilter(e.target.value)}
          className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs"
        >
          <option value="">All Health Statuses</option>
          <option value="HEALTHY">HEALTHY</option>
          <option value="DEGRADED">DEGRADED</option>
          <option value="FAILING">FAILING</option>
          <option value="BLOCKED">BLOCKED</option>
          <option value="DISABLED">DISABLED</option>
          <option value="UNKNOWN">UNKNOWN</option>
        </select>
      </div>

      {/* Registry list */}
      <div className="space-y-3">
        {sources.length === 0 ? (
          <div className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-600">
            No sources match the selected filters.
          </div>
        ) : (
          sources.map((src) => (
            <div
              key={src.id}
              className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-slate-200 bg-white p-4"
            >
              <div className="min-w-0 flex-1 space-y-1">
                <div className="flex flex-wrap items-center gap-2">
                  <p className="font-semibold text-slate-900">
                    {src.sourceName || src.authority.name}
                  </p>
                  <span className="rounded bg-blue-50 px-2 py-0.5 text-[11px] font-semibold text-blue-700">
                    {src.authority.code} · {src.stateCode}
                  </span>
                  <span className="rounded bg-slate-100 px-2 py-0.5 text-[11px] font-medium text-slate-700">
                    {src.collectorType}
                  </span>
                  <HealthBadge status={src.healthStatus} />
                </div>
                <p className="truncate text-xs text-slate-600">{src.endpointUrl}</p>
                <p className="text-[11px] text-slate-500">
                  Adapter: {src.adapterType} · Every {src.collectionIntervalMinutes}m · Policy:{' '}
                  {src.accessPolicy} · Last checked:{' '}
                  {src.lastCheckedAt ? new Date(src.lastCheckedAt).toLocaleString() : 'Never'}
                </p>
                {src.errorStatus && (
                  <p className="text-xs text-red-700">Last error: {src.errorStatus}</p>
                )}
              </div>

              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => handleToggleActive(src)}
                  className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
                >
                  {src.isActive ? 'Disable' : 'Enable'}
                </button>
                <button
                  type="button"
                  disabled={!src.isActive}
                  onClick={() => handleIngest(src.id)}
                  className="rounded-lg bg-blue-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-blue-700 disabled:opacity-40"
                >
                  Run Collect
                </button>
                <button
                  type="button"
                  onClick={() => handleDelete(src)}
                  className="rounded-lg border border-red-200 px-3 py-1.5 text-xs font-medium text-red-700 hover:bg-red-50"
                >
                  Delete
                </button>
              </div>
            </div>
          ))
        )}
      </div>
    </div>
  );
}

function HealthBadge({ status }: { status: string }) {
  const styles: Record<string, string> = {
    HEALTHY: 'bg-emerald-50 text-emerald-700',
    DEGRADED: 'bg-amber-50 text-amber-800',
    FAILING: 'bg-red-50 text-red-700',
    BLOCKED: 'bg-red-100 text-red-800',
    DISABLED: 'bg-slate-200 text-slate-600',
    UNKNOWN: 'bg-slate-100 text-slate-600',
  };
  return (
    <span className={`rounded px-2 py-0.5 text-[11px] font-semibold ${styles[status] ?? styles.UNKNOWN}`}>
      {status}
    </span>
  );
}
