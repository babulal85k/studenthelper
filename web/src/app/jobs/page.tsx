import type { Metadata } from 'next';
import Link from 'next/link';
import { publicApi } from '@/lib/public-api';

export const metadata: Metadata = {
  title: 'Latest Government Jobs & Recruitments',
  description: 'Search and filter verified Indian Central and State government vacancies.',
};

interface JobsSearchParams {
  q?: string;
  state?: string;
  authority?: string;
  category?: string;
  examType?: string;
  view?: string;
  qualification?: string;
  age?: string;
  closingBefore?: string;
  page?: string;
}

const VIEW_TABS = [
  { key: 'ALL', label: 'All Exams' },
  { key: 'OPEN', label: 'Currently Open' },
  { key: 'UPCOMING', label: 'Upcoming Exams' },
  { key: 'RECENTLY_ANNOUNCED', label: 'Recently Announced' },
  { key: 'POSTPONED', label: 'Postponed' },
  { key: 'CANCELLED', label: 'Cancelled' },
];

export default async function JobsPage({
  searchParams,
}: {
  searchParams: Promise<JobsSearchParams>;
}) {
  const sp = await searchParams;
  const page = Number(sp.page ?? 1) || 1;
  const activeView = sp.view ?? 'ALL';
  const { data, error } = await publicApi.listRecruitments({
    q: sp.q,
    state: sp.state,
    authority: sp.authority,
    category: sp.category,
    examType: sp.examType,
    view: activeView,
    qualification: sp.qualification,
    age: sp.age,
    closingBefore: sp.closingBefore,
    page,
  });

  const jobs = data?.items ?? [];

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Verified Government Examinations</h1>
        <p className="mt-1 text-sm text-slate-600">
          Every listing is sourced from official portals and clearly labeled by verification and
          lifecycle status.
        </p>
      </div>

      <div className="flex flex-wrap gap-2">
        {VIEW_TABS.map((tab) => {
          const isCurrent = activeView === tab.key;
          return (
            <Link
              key={tab.key}
              href={tab.key === 'ALL' ? '/jobs' : `/jobs?view=${tab.key}`}
              className={`rounded-full px-3.5 py-1.5 text-xs font-semibold transition ${
                isCurrent
                  ? 'bg-blue-700 text-white'
                  : 'border border-slate-200 bg-white text-slate-700 hover:border-blue-400'
              }`}
            >
              {tab.label}
            </Link>
          );
        })}
      </div>

      <form
        method="GET"
        className="grid grid-cols-1 gap-3 rounded-xl border border-slate-200 bg-white p-4 sm:grid-cols-2 lg:grid-cols-4"
      >
        {activeView !== 'ALL' && <input type="hidden" name="view" value={activeView} />}
        <input
          name="q"
          defaultValue={sp.q ?? ''}
          placeholder="Keyword / Exam / Ref No"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          name="state"
          defaultValue={sp.state ?? ''}
          placeholder="State Code (e.g. IN, CG, UP, MH)"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          name="authority"
          defaultValue={sp.authority ?? ''}
          placeholder="Authority (e.g. UPSC, SSC, RRB)"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          name="category"
          defaultValue={sp.category ?? ''}
          placeholder="Category (SSC, BANKING, STATE_PSC)"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          name="examType"
          defaultValue={sp.examType ?? ''}
          placeholder="Exam Type / Level (CENTRAL, STATE)"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          name="qualification"
          defaultValue={sp.qualification ?? ''}
          placeholder="Qualification (10th, 12th, Graduate)"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          name="age"
          type="number"
          min={14}
          max={70}
          defaultValue={sp.age ?? ''}
          placeholder="Your Age"
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <input
          name="closingBefore"
          type="date"
          defaultValue={sp.closingBefore ?? ''}
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />
        <div className="flex gap-2">
          <button
            type="submit"
            className="flex-1 rounded-lg bg-blue-700 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-800"
          >
            Filter
          </button>
          <Link
            href="/jobs"
            className="rounded-lg border border-slate-300 px-3 py-2 text-sm font-medium text-slate-700"
          >
            Reset
          </Link>
        </div>
      </form>

      {error && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900">
          Unable to query backend API ({error}).
        </div>
      )}

      {!error && jobs.length === 0 ? (
        <div className="rounded-xl border border-slate-200 bg-white p-8 text-center text-sm text-slate-600">
          No verified recruitments match your filters yet.
        </div>
      ) : (
        <div className="space-y-3">
          {jobs.map((job) => (
            <Link
              key={job.id}
              href={`/jobs/${job.id}`}
              className="block rounded-xl border border-slate-200 bg-white p-5 transition hover:border-blue-400"
            >
              <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                <span className="font-semibold text-blue-700">
                  {job.authorityName} ({job.authorityCode}) • Ref: {job.referenceNumber}
                </span>
                <span className="rounded-full bg-emerald-100 px-2.5 py-0.5 font-semibold text-emerald-800">
                  {job.verificationStatus}
                </span>
              </div>
              <h2 className="mt-1.5 text-lg font-semibold text-slate-900">{job.title}</h2>
              <p className="mt-2 text-sm text-slate-600">
                Vacancies: {job.vacancyCount ?? 'See official notice'} • Qualification:{' '}
                {job.qualificationSummary ?? 'See official notice'} • Last Date:{' '}
                {job.closingDateIso ?? 'Not specified'}
              </p>
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}
