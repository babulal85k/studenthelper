'use client';

import { useEffect, useState } from 'react';
import { adminApi, type AdminAuthorityDto } from '@/lib/admin-api';

export default function AuthoritiesPage() {
  const [authorities, setAuthorities] = useState<AdminAuthorityDto[]>([]);
  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [category, setCategory] = useState('STATE_PSC');
  const [stateCode, setStateCode] = useState('IN');
  const [officialWebsiteUrl, setOfficialWebsiteUrl] = useState('https://');
  const [error, setError] = useState<string | null>(null);
  const [message, setMessage] = useState<string | null>(null);

  async function load() {
    try {
      setAuthorities(await adminApi.listAuthorities());
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load authorities.');
    }
  }

  useEffect(() => {
    load();
  }, []);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setMessage(null);
    try {
      await adminApi.registerAuthority({ code, name, category, stateCode, officialWebsiteUrl });
      setMessage(`Saved authority ${code.toUpperCase()}.`);
      setCode('');
      setName('');
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to save authority.');
    }
  }

  return (
    <div className="space-y-6">
      <h1 className="text-2xl font-bold text-slate-900">Government Authorities Registry</h1>

      <form
        onSubmit={handleSubmit}
        className="grid grid-cols-1 gap-3 rounded-xl border border-slate-200 bg-white p-5 md:grid-cols-3"
      >
        <input
          required
          value={code}
          onChange={(e) => setCode(e.target.value)}
          placeholder="Code (e.g. CGPSC)"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          required
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder="Full Authority Name"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm md:col-span-2"
        />
        <input
          required
          value={category}
          onChange={(e) => setCategory(e.target.value)}
          placeholder="Category (UPSC, SSC, STATE_PSC)"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          required
          value={stateCode}
          onChange={(e) => setStateCode(e.target.value)}
          placeholder="State Code (IN, CG, UP)"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          required
          type="url"
          value={officialWebsiteUrl}
          onChange={(e) => setOfficialWebsiteUrl(e.target.value)}
          placeholder="https://official.gov.in"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <div className="md:col-span-3">
          <button
            type="submit"
            className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-700"
          >
            Register Authority
          </button>
        </div>
      </form>

      {message && <p className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-900">{message}</p>}
      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      <div className="rounded-xl border border-slate-200 bg-white p-5">
        <p className="text-sm font-semibold text-slate-900">Registered Authorities ({authorities.length})</p>
        <div className="mt-3 grid grid-cols-1 gap-3 md:grid-cols-2">
          {authorities.map((a) => (
            <div key={a.id} className="rounded-lg border border-slate-100 p-3 text-sm">
              <p className="font-semibold text-blue-700">
                {a.code} • {a.stateCode}
              </p>
              <p className="text-slate-800">{a.name}</p>
              <a
                href={a.officialWebsiteUrl}
                target="_blank"
                rel="noreferrer"
                className="text-xs text-blue-600 underline"
              >
                {a.officialWebsiteUrl}
              </a>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
