'use client';

import { useState } from 'react';
import languagesJson from '../../../../shared/constants/languages.json';

interface Citation {
  title: string;
  authorityName: string;
  url: string;
}

interface ChatTurn {
  id: string;
  role: 'user' | 'assistant';
  text: string;
  verifiedFactsNote?: string;
  citations?: Citation[];
}

const API_BASE =
  process.env.NEXT_PUBLIC_API_BASE_URL?.replace(/\/$/, '') ?? 'http://localhost:4000/api/v1';

const QUICK_PROMPTS = [
  'Explain photo & signature pixel and KB requirements',
  'How does the deterministic Eligibility Checker work?',
  'Explain typical Central & State government application stages',
];

export default function AssistantPage() {
  const [turns, setTurns] = useState<ChatTurn[]>([]);
  const [input, setInput] = useState('');
  const [languageCode, setLanguageCode] = useState('en');
  const [conversationId, setConversationId] = useState<string | null>(null);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function sendQuestion(override?: string) {
    const text = (override ?? input).trim();
    if (!text || sending) return;
    setInput('');
    setError(null);
    setTurns((prev) => [...prev, { id: `u-${Date.now()}`, role: 'user', text }]);
    setSending(true);

    try {
      const res = await fetch(`${API_BASE}/assistant/chat`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          message: text,
          languageCode,
          conversationId: conversationId ?? undefined,
        }),
      });
      if (!res.ok) {
        throw new Error(`API returned HTTP ${res.status}`);
      }
      const data = (await res.json()) as {
        conversationId: string;
        answer: string;
        verifiedFactsNote: string;
        citations: Citation[];
      };
      setConversationId(data.conversationId);
      setTurns((prev) => [
        ...prev,
        {
          id: `a-${Date.now()}`,
          role: 'assistant',
          text: data.answer,
          verifiedFactsNote: data.verifiedFactsNote,
          citations: data.citations,
        },
      ]);
    } catch (err) {
      setError(
        `Assistant API unreachable (${err instanceof Error ? err.message : 'offline'}). StudentHelper never fabricates recruitment dates or vacancies offline.`,
      );
    } finally {
      setSending(false);
    }
  }

  async function clearHistory() {
    if (conversationId) {
      await fetch(`${API_BASE}/assistant/conversations/${encodeURIComponent(conversationId)}`, {
        method: 'DELETE',
      }).catch(() => undefined);
    }
    setConversationId(null);
    setTurns([]);
    setError(null);
  }

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <header className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-blue-100 bg-white p-6 shadow-sm">
        <div>
          <span className="inline-block rounded-full bg-blue-50 px-3 py-1 text-xs font-semibold text-blue-700">
            Official-Source RAG Assistant
          </span>
          <h1 className="mt-2 text-2xl font-bold text-slate-900">StudentHelper AI Assistant</h1>
          <p className="mt-1 text-sm text-slate-600">
            Ask about verified recruitments, eligibility rules, or document preparation. Distinguishes
            verified official facts from interpretation and never submits forms or reads private files.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <select
            aria-label="Assistant Response Language"
            value={languageCode}
            onChange={(e) => setLanguageCode(e.target.value)}
            className="rounded-xl border border-slate-300 px-3 py-2 text-xs font-semibold"
          >
            {languagesJson.map((l) => (
              <option key={l.code} value={l.code}>
                {l.nativeName} ({l.englishName})
              </option>
            ))}
          </select>
          <button
            type="button"
            onClick={clearHistory}
            className="rounded-xl border border-slate-300 px-3 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
          >
            Clear History
          </button>
        </div>
      </header>

      {turns.length === 0 && (
        <div className="flex flex-wrap gap-2">
          {QUICK_PROMPTS.map((q) => (
            <button
              key={q}
              type="button"
              onClick={() => void sendQuestion(q)}
              className="rounded-full border border-blue-200 bg-blue-50 px-3.5 py-1.5 text-xs font-semibold text-blue-800 hover:bg-blue-100"
            >
              {q}
            </button>
          ))}
        </div>
      )}

      <div className="space-y-4">
        {turns.map((turn) => (
          <article
            key={turn.id}
            className={`rounded-2xl border p-4 shadow-sm ${
              turn.role === 'user'
                ? 'border-blue-200 bg-blue-50/70'
                : 'border-slate-200 bg-white'
            }`}
          >
            <p className="text-xs font-bold text-blue-700">
              {turn.role === 'user' ? 'You' : 'StudentHelper Assistant'}
            </p>
            <p className="mt-1 whitespace-pre-line text-sm text-slate-800">{turn.text}</p>
            {turn.verifiedFactsNote && (
              <p className="mt-2 text-xs font-medium text-slate-500">{turn.verifiedFactsNote}</p>
            )}
            {turn.citations && turn.citations.length > 0 && (
              <div className="mt-3 flex flex-wrap gap-2">
                {turn.citations.map((c) => (
                  <a
                    key={c.url}
                    href={c.url}
                    target="_blank"
                    rel="noreferrer"
                    className="rounded-lg border border-emerald-200 bg-emerald-50 px-2.5 py-1 text-xs font-semibold text-emerald-800 hover:underline"
                  >
                    Official Source: {c.authorityName} — {c.title} ↗
                  </a>
                ))}
              </div>
            )}
          </article>
        ))}
      </div>

      {error && (
        <div className="rounded-xl border border-rose-200 bg-rose-50 p-4 text-xs text-rose-900">
          {error}
        </div>
      )}

      <form
        onSubmit={(e) => {
          e.preventDefault();
          void sendQuestion();
        }}
        className="flex gap-2 rounded-2xl border border-slate-200 bg-white p-3 shadow-sm"
      >
        <input
          value={input}
          onChange={(e) => setInput(e.target.value)}
          placeholder="Ask about notifications, eligibility, or photo/PDF specs..."
          className="flex-1 rounded-xl border border-slate-300 px-3 py-2 text-sm"
        />
        <button
          type="submit"
          disabled={sending || !input.trim()}
          className="rounded-xl bg-blue-700 px-5 py-2 text-sm font-semibold text-white hover:bg-blue-800 disabled:opacity-50"
        >
          {sending ? 'Sending...' : 'Ask'}
        </button>
      </form>
    </div>
  );
}
