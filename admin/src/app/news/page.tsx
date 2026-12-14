'use client';

import { useEffect, useState } from 'react';
import { adminApi, type AdminNewsDto } from '@/lib/admin-api';

export default function NewsCmsPage() {
  const [articles, setArticles] = useState<AdminNewsDto[]>([]);
  const [categorySlug, setCategorySlug] = useState('VACANCY_NEWS');
  const [sourceName, setSourceName] = useState('');
  const [sourceUrl, setSourceUrl] = useState('https://');
  const [title, setTitle] = useState('');
  const [summary, setSummary] = useState('');
  const [stateCode, setStateCode] = useState('IN');
  const [error, setError] = useState<string | null>(null);
  const [message, setMessage] = useState<string | null>(null);

  async function load() {
    try {
      setArticles(await adminApi.listNews());
      setError(null);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to load News CMS.');
    }
  }

  useEffect(() => {
    load();
  }, []);

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setMessage(null);
    try {
      await adminApi.createNewsDraft({
        categorySlug,
        sourceName,
        sourceUrl,
        title,
        summary,
        stateCode,
        publishedAtIso: new Date().toISOString(),
      });
      setMessage('Created news draft in PENDING_REVIEW.');
      setTitle('');
      setSummary('');
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to create news draft.');
    }
  }

  return (
    <div className="space-y-6">
      <h1 className="text-2xl font-bold text-slate-900">News, Admit Cards &amp; Results CMS</h1>

      <form
        onSubmit={handleCreate}
        className="grid grid-cols-1 gap-3 rounded-xl border border-slate-200 bg-white p-5 md:grid-cols-2"
      >
        <input
          required
          value={categorySlug}
          onChange={(e) => setCategorySlug(e.target.value)}
          placeholder="Category (VACANCY_NEWS, ADMIT_CARD, RESULT, CURRENT_AFFAIRS)"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          required
          value={stateCode}
          onChange={(e) => setStateCode(e.target.value)}
          placeholder="State Code (IN, CG, MH)"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          required
          value={sourceName}
          onChange={(e) => setSourceName(e.target.value)}
          placeholder="Publishing Authority / Official Source Name"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          required
          type="url"
          value={sourceUrl}
          onChange={(e) => setSourceUrl(e.target.value)}
          placeholder="https://official-source.gov.in/..."
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          required
          value={title}
          onChange={(e) => setTitle(e.target.value)}
          placeholder="Notice / Article Title"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm md:col-span-2"
        />
        <textarea
          required
          rows={3}
          value={summary}
          onChange={(e) => setSummary(e.target.value)}
          placeholder="Factual summary grounded in official notice…"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm md:col-span-2"
        />
        <div className="md:col-span-2">
          <button
            type="submit"
            className="rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-700"
          >
            Save Draft for Review
          </button>
        </div>
      </form>

      {message && <p className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-900">{message}</p>}
      {error && <p className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      <div className="space-y-3">
        {articles.map((article) => (
          <article key={article.id} className="rounded-xl border border-slate-200 bg-white p-4">
            <div className="flex items-center justify-between text-xs text-slate-500">
              <span>{article.category.name} • {article.stateCode}</span>
              <span className="font-semibold text-blue-700">{article.verificationState}</span>
            </div>
            <h2 className="mt-1 font-semibold text-slate-900">{article.title}</h2>
            <p className="mt-1 text-sm text-slate-600">{article.summary}</p>
          </article>
        ))}
      </div>
    </div>
  );
}
