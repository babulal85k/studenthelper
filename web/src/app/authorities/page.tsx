import type { Metadata } from 'next';
import Link from 'next/link';
import authoritiesJson from '../../../../shared/constants/authorities.json';

export const metadata: Metadata = {
  title: 'Government Recruitment Authorities',
  description: 'Official Central and State recruitment boards including UPSC, SSC, RRB, IBPS, Defence, State PSCs, and PSUs.',
};

export default function AuthoritiesDirectoryPage() {
  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">Government Recruitment Authorities</h1>
        <p className="mt-1 text-sm text-slate-600">
          Filter verified recruitments by board or open the authority&apos;s official government portal directly.
        </p>
      </div>

      <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
        {authoritiesJson.map((auth) => (
          <div key={auth.code} className="rounded-xl border border-slate-200 bg-white p-5">
            <div className="flex items-center justify-between text-xs">
              <span className="font-bold text-blue-700">{auth.code}</span>
              <span className="rounded-full bg-slate-100 px-2.5 py-0.5 text-slate-700">
                {auth.category.replace('_', ' ')} • {auth.stateCode}
              </span>
            </div>
            <h2 className="mt-1.5 font-semibold text-slate-900">{auth.name}</h2>
            <div className="mt-3 flex flex-wrap gap-4 text-xs font-semibold">
              <Link href={`/jobs?authority=${auth.code}`} className="text-blue-700 hover:underline">
                View Verified Vacancies →
              </Link>
              <a
                href={auth.officialWebsiteUrl}
                target="_blank"
                rel="noreferrer"
                className="text-slate-600 hover:underline"
              >
                Official Website ↗
              </a>
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}
