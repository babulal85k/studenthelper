import type { Metadata } from 'next';
import Link from 'next/link';

export const metadata: Metadata = {
  title: 'Student Sign-In | ExamSaathi',
  description:
    'Optional Firebase Authentication sign-in to sync saved recruitments and notification preferences across Android and Web.',
};

export default function StudentLoginPage() {
  return (
    <div className="mx-auto max-w-xl space-y-6 rounded-2xl border border-slate-200 bg-white p-6 shadow-sm sm:p-8">
      <header>
        <span className="inline-block rounded-full bg-emerald-50 px-3 py-1 text-xs font-semibold text-emerald-700">
          Optional Account
        </span>
        <h1 className="mt-2 text-2xl font-bold text-slate-900">Sign In to Sync Preferences</h1>
        <p className="mt-2 text-sm text-slate-600">
          No account is required to browse verified recruitments, run deterministic eligibility
          checks, or use the offline Android Photo, Signature, Scanner, and PDF tools.
        </p>
      </header>

      <div className="rounded-xl border border-blue-100 bg-blue-50 p-4 text-xs text-blue-900">
        <p className="font-semibold">Firebase Authentication Sync</p>
        <p className="mt-1">
          Configure <code>NEXT_PUBLIC_FIREBASE_API_KEY</code> and{' '}
          <code>NEXT_PUBLIC_FIREBASE_PROJECT_ID</code> in your deployment environment to enable
          cross-device sync of saved recruitments and deadline reminders via{' '}
          <code>/api/v1/users/me</code>. Private Document Vault files remain local-only on Android
          and are never uploaded automatically.
        </p>
      </div>

      <div className="flex flex-wrap gap-3">
        <Link
          href="/dashboard"
          className="rounded-xl bg-blue-700 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-800"
        >
          Continue Without Account
        </Link>
        <Link
          href="/jobs"
          className="rounded-xl border border-slate-300 px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
        >
          Browse Latest Jobs
        </Link>
      </div>
    </div>
  );
}
