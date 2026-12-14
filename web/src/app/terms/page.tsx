import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Terms of Service | ExamSaathi',
  description:
    'Terms of Service for ExamSaathi competitive examination assistance platform in India.',
};

export default function TermsPage() {
  return (
    <article className="mx-auto max-w-4xl space-y-6 rounded-2xl border border-slate-200 bg-white p-6 shadow-sm sm:p-8">
      <header className="border-b border-slate-100 pb-4">
        <h1 className="text-2xl font-bold text-slate-900 sm:text-3xl">Terms of Service</h1>
        <p className="mt-1 text-xs text-slate-500">ExamSaathi Platform Usage Terms</p>
      </header>

      <section className="space-y-2 text-sm text-slate-700">
        <h2 className="text-base font-bold text-slate-900">1. Informational Assistance Only</h2>
        <p>
          ExamSaathi is an independent competitive examination assistance platform and is not
          affiliated with, endorsed by, or operating on behalf of any Central or State Government
          recruitment authority (including UPSC, SSC, RRB, IBPS, State PSCs, or Police/Defence
          boards).
        </p>
      </section>

      <section className="space-y-2 text-sm text-slate-700">
        <h2 className="text-base font-bold text-slate-900">2. Official Notification Precedence</h2>
        <p>
          Every published recruitment entry undergoes an internal human verification workflow and
          links directly to the official authority notification and application portal. However,
          in case of any discrepancy, corrigendum, extension, or cancellation, the official
          notification published by the recruiting authority strictly prevails.
        </p>
      </section>

      <section className="space-y-2 text-sm text-slate-700">
        <h2 className="text-base font-bold text-slate-900">
          3. Eligibility Guidance &amp; AI Assistant Limitations
        </h2>
        <p>
          ExamSaathi&apos;s deterministic eligibility checker and AI assistant provide guidance
          based on available rules and cited notices. Neither constitutes an official eligibility
          determination or guarantee of acceptance, and ExamSaathi never submits applications on
          behalf of candidates.
        </p>
      </section>

      <section className="space-y-2 text-sm text-slate-700">
        <h2 className="text-base font-bold text-slate-900">4. Machine Translation Notice</h2>
        <p>
          Where recruitment summaries are machine-translated into regional Indian languages prior
          to human review, they are explicitly labeled. Always verify numeric age limits, cutoff
          dates, and fee rules against the original official notification.
        </p>
      </section>

      <section className="space-y-2 text-sm text-slate-700">
        <h2 className="text-base font-bold text-slate-900">5. Document Tools Responsibility</h2>
        <p>
          Offline Photo, Signature, Scanner, and PDF tools verify file dimensions and file sizes
          locally. Candidates remain responsible for inspecting final outputs before uploading them
          to official government portals.
        </p>
      </section>
    </article>
  );
}
