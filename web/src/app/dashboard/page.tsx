'use client';

import Link from 'next/link';
import { useEffect, useState } from 'react';

interface LocalTrackedApp {
  id: string;
  title: string;
  authority: string;
  closingDate: string;
  status: string;
  checklist: Array<{ id: string; label: string; done: boolean }>;
}

const STORAGE_KEY = 'examsaathi_web_tracker_v1';

const DEFAULT_CHECKLIST = [
  { id: 'photo', label: 'Prepare application photograph as per official specs', done: false },
  { id: 'sig', label: 'Prepare cleaned signature image', done: false },
  { id: 'docs', label: 'Verify educational & category certificates', done: false },
  { id: 'elig', label: 'Verify age cutoff & qualification rules', done: false },
  { id: 'portal', label: 'Submit application & save receipt from official portal', done: false },
];

export default function StudentDashboardPage() {
  const [apps, setApps] = useState<LocalTrackedApp[]>([]);
  const [title, setTitle] = useState('');
  const [authority, setAuthority] = useState('');
  const [closingDate, setClosingDate] = useState('');

  useEffect(() => {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (raw) setApps(JSON.parse(raw) as LocalTrackedApp[]);
    } catch {
      // Ignore storage errors
    }
  }, []);

  function persist(next: LocalTrackedApp[]) {
    setApps(next);
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
    } catch {
      // Ignore storage errors
    }
  }

  function handleAdd(e: React.FormEvent) {
    e.preventDefault();
    if (!title.trim()) return;
    const item: LocalTrackedApp = {
      id: `track-${Date.now()}`,
      title: title.trim(),
      authority: authority.trim() || 'Official Authority',
      closingDate: closingDate || 'See notification',
      status: 'SAVED',
      checklist: DEFAULT_CHECKLIST.map((c) => ({ ...c })),
    };
    persist([item, ...apps]);
    setTitle('');
    setAuthority('');
    setClosingDate('');
  }

  function toggleItem(appId: string, itemId: string) {
    persist(
      apps.map((a) =>
        a.id !== appId
          ? a
          : {
              ...a,
              checklist: a.checklist.map((c) => (c.id === itemId ? { ...c, done: !c.done } : c)),
            },
      ),
    );
  }

  function updateStatus(appId: string, status: string) {
    persist(apps.map((a) => (a.id === appId ? { ...a, status } : a)));
  }

  function removeApp(appId: string) {
    persist(apps.filter((a) => a.id !== appId));
  }

  return (
    <div className="space-y-6">
      <header className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Student Dashboard &amp; Application Tracker</h1>
          <p className="mt-1 text-sm text-slate-600">
            Track your saved recruitments and preparation checklists locally in your browser — no
            mandatory login required.
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Link
            href="/eligibility"
            className="rounded-xl bg-blue-700 px-4 py-2 text-xs font-semibold text-white hover:bg-blue-800"
          >
            Eligibility Checker
          </Link>
          <Link
            href="/profile"
            className="rounded-xl border border-slate-300 bg-white px-4 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
          >
            Edit Profile
          </Link>
        </div>
      </header>

      <form
        onSubmit={handleAdd}
        className="grid gap-3 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm sm:grid-cols-4"
      >
        <input
          value={title}
          onChange={(e) => setTitle(e.target.value)}
          placeholder="Recruitment title / Advt No."
          className="rounded-xl border border-slate-300 px-3 py-2 text-sm sm:col-span-2"
        />
        <input
          value={authority}
          onChange={(e) => setAuthority(e.target.value)}
          placeholder="Authority (e.g. SSC, RRB)"
          className="rounded-xl border border-slate-300 px-3 py-2 text-sm"
        />
        <div className="flex gap-2">
          <input
            type="date"
            value={closingDate}
            onChange={(e) => setClosingDate(e.target.value)}
            className="w-full rounded-xl border border-slate-300 px-2 py-2 text-sm"
          />
          <button
            type="submit"
            className="shrink-0 rounded-xl bg-blue-700 px-4 py-2 text-xs font-semibold text-white hover:bg-blue-800"
          >
            Track
          </button>
        </div>
      </form>

      {apps.length === 0 ? (
        <div className="rounded-2xl border border-dashed border-slate-300 bg-white p-8 text-center">
          <p className="font-semibold text-slate-800">No tracked applications yet</p>
          <p className="mt-1 text-sm text-slate-600">
            Add an examination above or browse{' '}
            <Link href="/jobs" className="font-semibold text-blue-700 underline">
              Verified Recruitments
            </Link>{' '}
            to plan your application checklist.
          </p>
        </div>
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {apps.map((app) => (
            <article key={app.id} className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
              <div className="flex items-start justify-between gap-2">
                <div>
                  <span className="text-xs font-bold text-blue-700">{app.authority}</span>
                  <h2 className="font-bold text-slate-900">{app.title}</h2>
                  <p className="text-xs text-slate-500">Closing: {app.closingDate}</p>
                </div>
                <button
                  onClick={() => removeApp(app.id)}
                  className="text-xs font-semibold text-rose-600 hover:underline"
                >
                  Remove
                </button>
              </div>

              <div className="mt-3">
                <label className="text-xs font-semibold text-slate-600">
                  Stage:{' '}
                  <select
                    value={app.status}
                    onChange={(e) => updateStatus(app.id, e.target.value)}
                    className="ml-1 rounded-lg border border-slate-300 px-2 py-1 text-xs"
                  >
                    <option value="SAVED">Saved</option>
                    <option value="PREPARING_DOCS">Preparing Documents</option>
                    <option value="APPLIED">Applied</option>
                    <option value="ADMIT_CARD_READY">Admit Card Ready</option>
                    <option value="EXAM_COMPLETED">Exam Completed</option>
                    <option value="RESULT_CHECKED">Result Checked</option>
                  </select>
                </label>
              </div>

              <ul className="mt-3 space-y-1.5 text-xs text-slate-700">
                {app.checklist.map((item) => (
                  <li key={item.id} className="flex items-center gap-2">
                    <input
                      type="checkbox"
                      checked={item.done}
                      onChange={() => toggleItem(app.id, item.id)}
                    />
                    <span className={item.done ? 'line-through text-slate-400' : ''}>{item.label}</span>
                  </li>
                ))}
              </ul>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}
