import type { Metadata } from 'next';
import Link from 'next/link';
import statesJson from '../../../../shared/constants/states.json';

export const metadata: Metadata = {
  title: 'State-Wise Government Recruitments',
  description: 'Browse verified Central Government, 28 States, and 8 Union Territories recruitment feeds.',
};

export default function StatesDirectoryPage() {
  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">State-Wise Recruitment Coverage</h1>
        <p className="mt-1 text-sm text-slate-600">
          Select Central Government or any Indian State / Union Territory to filter verified vacancies.
        </p>
      </div>

      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
        {statesJson.map((region) => (
          <Link
            key={region.code}
            href={`/jobs?state=${region.code}`}
            className="flex items-center justify-between rounded-xl border border-slate-200 bg-white p-4 transition hover:border-blue-400"
          >
            <div>
              <p className="font-semibold text-slate-900">{region.name}</p>
              <p className="text-xs text-slate-500">
                {region.isUnionTerritory ? 'Union Territory' : region.code === 'IN' ? 'All India' : 'State'}
              </p>
            </div>
            <span className="rounded-md bg-blue-50 px-2.5 py-1 text-xs font-bold text-blue-700">
              {region.code}
            </span>
          </Link>
        ))}
      </div>
    </div>
  );
}
