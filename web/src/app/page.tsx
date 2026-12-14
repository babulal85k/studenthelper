import Link from 'next/link';
import { publicApi } from '@/lib/public-api';

const QUICK_CATEGORIES = ['UPSC', 'SSC', 'RRB', 'BANKING', 'DEFENCE', 'STATE_PSC', 'TEACHING', 'PSU'];

export default async function HomePage() {
  const { data, error } = await publicApi.listRecruitments({ page: 1 });
  const latestJobs = data?.items ?? [];

  return (
    <div className="space-y-10">
      <section className="rounded-2xl bg-blue-700 p-8 text-white shadow-sm">
        <p className="text-xs font-semibold uppercase tracking-wider text-blue-100">
          Central + All 28 States &amp; 8 UTs • Official Notice Verification
        </p>
        <h1 className="mt-2 text-3xl font-bold sm:text-4xl">
          StudentHelper — One App. Every Exam. Every Opportunity.
        </h1>
        <p className="mt-3 max-w-2xl text-sm text-blue-50 sm:text-base">
          Search verified Indian government recruitments, check deterministic eligibility rules,
          and prepare application photos, signatures, scans, and PDFs privately offline.
        </p>

        <form action="/jobs" method="GET" className="mt-6 flex flex-col gap-3 sm:flex-row">
          <input
            type="search"
            name="q"
            placeholder="Search SSC, UPSC, RRB, State PSC, reference number…"
            className="flex-1 rounded-xl bg-white px-4 py-3 text-sm text-slate-900 placeholder:text-slate-500"
          />
          <button
            type="submit"
            className="rounded-xl bg-slate-900 px-6 py-3 text-sm font-semibold text-white hover:bg-slate-800"
          >
            Search Vacancies
          </button>
        </form>

        <div className="mt-5 flex flex-wrap gap-2">
          {QUICK_CATEGORIES.map((cat) => (
            <Link
              key={cat}
              href={`/jobs?category=${cat}`}
              className="rounded-full bg-blue-600/80 px-3 py-1 text-xs font-medium text-white hover:bg-blue-500"
            >
              {cat.replace('_', ' ')}
            </Link>
          ))}
        </div>
      </section>

      <section className="space-y-4">
        <div className="flex items-center justify-between">
          <h2 className="text-xl font-bold text-slate-900">Latest Verified Vacancies</h2>
          <Link href="/jobs" className="text-sm font-semibold text-blue-700 hover:underline">
            View all →
          </Link>
        </div>

        {error && (
          <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900">
            Live recruitment feed is currently unreachable ({error}). Start the StudentHelper NestJS API
            to load verified vacancies from PostgreSQL.
          </div>
        )}

        {!error && latestJobs.length === 0 && (
          <div className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-600">
            No published verified vacancies are in the database yet. Official recruitments appear
            here after human verification in the Admin Console.
          </div>
        )}

        {latestJobs.length > 0 && (
          <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
            {latestJobs.slice(0, 6).map((job) => (
              <Link
                key={job.id}
                href={`/jobs/${job.id}`}
                className="block rounded-xl border border-slate-200 bg-white p-5 transition hover:border-blue-400"
              >
                <div className="flex items-center justify-between gap-2 text-xs">
                  <span className="font-semibold text-blue-700">
                    {job.authorityCode} • {job.referenceNumber}
                  </span>
                  <span className="rounded-full bg-emerald-100 px-2.5 py-0.5 font-semibold text-emerald-800">
                    {job.verificationStatus}
                  </span>
                </div>
                <h3 className="mt-2 font-semibold text-slate-900">{job.title}</h3>
                <p className="mt-2 text-xs text-slate-600">
                  Vacancies: {job.vacancyCount ?? 'See official notice'} • Closes:{' '}
                  {job.closingDateIso ?? 'Not specified'}
                </p>
              </Link>
            ))}
          </div>
        )}
      </section>

      <section className="grid grid-cols-1 gap-4 md:grid-cols-3">
        <Link
          href="/states"
          className="rounded-xl border border-slate-200 bg-white p-5 hover:border-blue-400"
        >
          <h3 className="font-semibold text-blue-700">State-Wise Recruitment</h3>
          <p className="mt-1 text-sm text-slate-600">
            Browse verified Central Government + all 28 States and 8 Union Territories.
          </p>
        </Link>
        <Link
          href="/authorities"
          className="rounded-xl border border-slate-200 bg-white p-5 hover:border-blue-400"
        >
          <h3 className="font-semibold text-blue-700">Authority Registry</h3>
          <p className="mt-1 text-sm text-slate-600">
            Direct portals for UPSC, SSC, RRB, IBPS, Defence, State PSCs, Police, Teaching &amp; PSUs.
          </p>
        </Link>
        <Link
          href="/photo-tools"
          className="rounded-xl border border-slate-200 bg-white p-5 hover:border-blue-400"
        >
          <h3 className="font-semibold text-blue-700">Offline Photo, Scanner &amp; PDF Tools</h3>
          <p className="mt-1 text-sm text-slate-600">
            Prepare exact KB photos, clean signatures, scan certificates with OCR, and manage PDFs locally on Android.
          </p>
        </Link>
      </section>
    </div>
  );
}
