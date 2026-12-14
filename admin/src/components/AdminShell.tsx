'use client';

import Link from 'next/link';
import { usePathname, useSearchParams } from 'next/navigation';
import { Suspense, useState, type FormEvent } from 'react';
import { useFirebaseAdmin } from '@/components/FirebaseAdminProvider';
import { FIREBASE_PROJECT_ID } from '@/lib/firebase-client';
import { ADMIN_NAV_MODULES } from '@/lib/rbac';

const PRIMARY_NAV = [
  {
    id: 'autofetch',
    href: '/?tab=autofetch',
    label: 'Auto-Fetch & Add Exams',
    hint: 'Find or paste exam links',
  },
  {
    id: 'exam-discovery',
    href: '/exam-discovery',
    label: 'Automatic Exam Discovery',
    hint: 'Nationwide engine & review',
  },
  {
    id: 'recruitments',
    href: '/?tab=recruitments',
    label: 'Published Exams',
    hint: 'Vacancies live in app',
  },
  {
    id: 'notices',
    href: '/?tab=notices',
    label: 'Admit Cards & Results',
    hint: 'Results, keys & news',
  },
  {
    id: 'calendar',
    href: '/?tab=calendar',
    label: 'Exam Dates Calendar',
    hint: 'Exam & deadline dates',
  },
  {
    id: 'authorities',
    href: '/?tab=authorities',
    label: 'Exam Boards & Sites',
    hint: 'UPSC, SSC, CGPSC, etc.',
  },
];

function AdminShellInner({ children }: { children: React.ReactNode }) {
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const currentTab = searchParams.get('tab') || 'autofetch';

  const { identity, authLoading, authError, signIn, signOut } = useFirebaseAdmin();
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [showAdvancedNav, setShowAdvancedNav] = useState(false);
  const [email, setEmail] = useState('babulalmandal85k@gmail.com');
  const [password, setPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  async function handleLoginSubmit(e: FormEvent) {
    e.preventDefault();
    setFormError(null);
    if (!email.trim() || !password) {
      setFormError('Please enter both your email and password.');
      return;
    }
    setSubmitting(true);
    try {
      await signIn(email, password);
      setPassword('');
    } catch (err: unknown) {
      setFormError(err instanceof Error ? err.message : 'Sign-in failed.');
    } finally {
      setSubmitting(false);
    }
  }

  if (authLoading) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-50 p-6">
        <div className="w-full max-w-sm rounded-2xl border border-slate-200 bg-white p-8 text-center shadow-sm">
          <div className="mx-auto h-8 w-8 animate-spin rounded-full border-2 border-blue-600 border-t-transparent" />
          <p className="mt-4 text-sm font-medium text-slate-700">Opening StudentHelper Admin…</p>
        </div>
      </div>
    );
  }

  if (!identity) {
    const displayedError = formError || authError;
    return (
      <div className="flex min-h-screen items-center justify-center bg-gradient-to-br from-slate-50 via-blue-50/40 to-slate-100 p-6">
        <div className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-8 shadow-sm">
          <div className="flex items-center gap-3">
            <img src="/logo.svg" alt="StudentHelper Admin" className="h-11 w-11 rounded-xl" />
            <div>
              <h1 className="text-xl font-extrabold tracking-tight text-slate-900">
                StudentHelper Admin
              </h1>
              <p className="text-xs text-slate-500">Sign in to add &amp; manage exams</p>
            </div>
          </div>

          {displayedError && (
            <div className="mt-5 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
              {displayedError}
            </div>
          )}

          <form onSubmit={handleLoginSubmit} className="mt-6 space-y-4">
            <div>
              <label
                htmlFor="admin-email"
                className="block text-sm font-semibold text-slate-700"
              >
                Admin Email
              </label>
              <input
                id="admin-email"
                type="email"
                autoComplete="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="your-email@gmail.com"
                className="mt-1.5 w-full rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-sm text-slate-900 outline-none transition focus:border-blue-600 focus:ring-2 focus:ring-blue-100"
              />
            </div>

            <div>
              <label
                htmlFor="admin-password"
                className="block text-sm font-semibold text-slate-700"
              >
                Password
              </label>
              <input
                id="admin-password"
                type="password"
                autoComplete="current-password"
                required
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="Enter your password"
                className="mt-1.5 w-full rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-sm text-slate-900 outline-none transition focus:border-blue-600 focus:ring-2 focus:ring-blue-100"
              />
            </div>

            <button
              type="submit"
              disabled={submitting}
              className="w-full rounded-xl bg-blue-600 px-4 py-3 text-sm font-semibold text-white transition hover:bg-blue-700 disabled:opacity-60"
            >
              {submitting ? 'Signing in…' : 'Sign In'}
            </button>
          </form>

          <p className="mt-5 text-center text-xs text-slate-400">
            Connected to Firebase project {FIREBASE_PROJECT_ID}
          </p>
        </div>
      </div>
    );
  }

  return (
    <div className="flex min-h-screen bg-slate-50 text-slate-900">
      <aside
        className={`${
          sidebarOpen ? 'block' : 'hidden'
        } fixed inset-y-0 left-0 z-30 flex w-64 flex-col justify-between overflow-y-auto border-r border-slate-200 bg-white p-4 lg:static lg:flex`}
      >
        <div>
          <div className="mb-5 flex items-center justify-between border-b border-slate-100 pb-4">
            <Link href="/?tab=autofetch" className="flex items-center gap-2.5">
              <img src="/logo.svg" alt="StudentHelper" className="h-9 w-9 rounded-lg" />
              <div>
                <p className="text-sm font-extrabold text-blue-700">StudentHelper</p>
                <p className="text-xs text-slate-500">Admin Panel</p>
              </div>
            </Link>
            <button
              type="button"
              onClick={() => setSidebarOpen(false)}
              className="rounded-lg border border-slate-200 px-2 py-1 text-xs lg:hidden"
            >
              Close
            </button>
          </div>

          <p className="mb-2 px-3 text-[11px] font-bold uppercase tracking-wider text-slate-400">
            Main Menu
          </p>
          <nav className="space-y-1">
            {PRIMARY_NAV.map((item) => {
              const active =
                item.id === 'exam-discovery'
                  ? pathname === '/exam-discovery'
                  : pathname === '/' && currentTab === item.id;
              return (
                <Link
                  key={item.id}
                  href={item.href}
                  onClick={() => setSidebarOpen(false)}
                  className={`block rounded-xl px-3 py-2.5 transition ${
                    active
                      ? 'bg-blue-600 text-white shadow-xs'
                      : 'text-slate-700 hover:bg-blue-50 hover:text-blue-700'
                  }`}
                >
                  <span className="block text-sm font-semibold">{item.label}</span>
                  <span
                    className={`block text-[11px] ${
                      active ? 'text-blue-100' : 'text-slate-400'
                    }`}
                  >
                    {item.hint}
                  </span>
                </Link>
              );
            })}
          </nav>

          {/* Optional advanced backend links, tucked away cleanly */}
          <div className="mt-6 border-t border-slate-100 pt-4">
            <button
              type="button"
              onClick={() => setShowAdvancedNav((v) => !v)}
              className="flex w-full items-center justify-between rounded-lg px-3 py-2 text-xs font-semibold text-slate-500 hover:bg-slate-50 hover:text-slate-700"
            >
              <span>Advanced Server Tools</span>
              <span>{showAdvancedNav ? '▾' : '▸'}</span>
            </button>
            {showAdvancedNav && (
              <div className="mt-1 space-y-0.5 pl-2">
                {ADMIN_NAV_MODULES.filter((m) => m.href !== '/').map((mod) => (
                  <Link
                    key={mod.slug}
                    href={mod.href}
                    onClick={() => setSidebarOpen(false)}
                    className={`block rounded-lg px-3 py-1.5 text-xs font-medium ${
                      pathname === mod.href
                        ? 'bg-slate-900 text-white'
                        : 'text-slate-500 hover:bg-slate-100 hover:text-slate-800'
                    }`}
                  >
                    {mod.label}
                  </Link>
                ))}
              </div>
            )}
          </div>
        </div>

        <div className="mt-6 rounded-xl border border-slate-100 bg-slate-50 p-3 text-xs">
          <p className="truncate font-semibold text-slate-800">{identity.email}</p>
          <p className="mt-0.5 text-[11px] text-emerald-700">Admin access active</p>
          <a
            href={`https://console.firebase.google.com/project/${FIREBASE_PROJECT_ID}/firestore`}
            target="_blank"
            rel="noreferrer"
            className="mt-2 inline-block text-[11px] font-semibold text-blue-600 hover:underline"
          >
            Open Firebase Console ↗
          </a>
        </div>
      </aside>

      <div className="flex flex-1 flex-col">
        <header className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-200 bg-white px-5 py-3">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setSidebarOpen((prev) => !prev)}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm font-medium lg:hidden"
            >
              Menu
            </button>
            <span className="inline-flex items-center gap-2 rounded-full bg-emerald-50 px-3 py-1 text-xs font-semibold text-emerald-700">
              <span className="h-2 w-2 rounded-full bg-emerald-500" />
              Connected to StudentHelper App
            </span>
          </div>

          <div className="flex items-center gap-3">
            <span className="hidden text-xs text-slate-600 sm:inline">{identity.email}</span>
            <button
              type="button"
              onClick={() => {
                void signOut();
              }}
              className="rounded-lg border border-slate-300 bg-white px-3.5 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-100"
            >
              Sign Out
            </button>
          </div>
        </header>

        <main className="mx-auto w-full max-w-5xl flex-1 p-5 sm:p-8">{children}</main>
      </div>
    </div>
  );
}

export function AdminShell({ children }: { children: React.ReactNode }) {
  return (
    <Suspense
      fallback={
        <div className="flex min-h-screen items-center justify-center bg-slate-50 p-6 text-sm text-slate-500">
          Loading Admin Panel…
        </div>
      }
    >
      <AdminShellInner>{children}</AdminShellInner>
    </Suspense>
  );
}
