import Link from 'next/link';
import { publicApi, type LiveRadarItemDto } from '@/lib/public-api';

const STATE_QUICK_FILTERS = ['ALL', 'IN', 'CG', 'MP', 'UP', 'MH', 'RJ', 'BR'];

function StatusBadge({ item }: { item: LiveRadarItemDto }) {
  if (item.statusBadge === 'PUBLISHED') {
    return (
      <span className="rounded-full bg-emerald-100 px-2.5 py-0.5 text-[11px] font-bold text-emerald-800">
        PUBLISHED · Verified
      </span>
    );
  }
  if (item.statusBadge === 'VERIFIED') {
    return (
      <span className="rounded-full bg-blue-100 px-2.5 py-0.5 text-[11px] font-bold text-blue-800">
        VERIFIED
      </span>
    );
  }
  return (
    <span className="rounded-full bg-amber-100 px-2.5 py-0.5 text-[11px] font-bold text-amber-900">
      DISCOVERED · Unverified
    </span>
  );
}

function RadarSection({
  title,
  subtitle,
  items,
}: {
  title: string;
  subtitle: string;
  items: LiveRadarItemDto[];
}) {
  return (
    <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs">
      <div className="mb-4">
        <h2 className="text-lg font-bold text-slate-900">{title}</h2>
        <p className="text-xs text-slate-600">{subtitle}</p>
      </div>
      {items.length === 0 ? (
        <p className="text-sm text-slate-500">No items currently in this feed.</p>
      ) : (
        <div className="space-y-3">
          {items.map((item) => (
            <article
              key={`${title}-${item.id}`}
              className="flex flex-wrap items-start justify-between gap-3 rounded-xl border border-slate-100 bg-slate-50/70 p-3.5"
            >
              <div className="min-w-0 flex-1 space-y-1">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="rounded bg-blue-50 px-2 py-0.5 text-[11px] font-semibold text-blue-700">
                    {item.authorityCode}
                  </span>
                  <StatusBadge item={item} />
                  {item.vacancyCount !== null && (
                    <span className="text-[11px] font-semibold text-slate-700">
                      {item.vacancyCount.toLocaleString('en-IN')} Vacancies
                    </span>
                  )}
                </div>
                <p className="text-sm font-semibold text-slate-900">{item.title}</p>
                {item.note && <p className="text-xs text-slate-600">{item.note}</p>}
              </div>
              {item.officialUrl && (
                <a
                  href={item.officialUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="rounded-lg border border-blue-200 bg-white px-3 py-1.5 text-xs font-semibold text-blue-700 hover:bg-blue-50"
                >
                  Official Link
                </a>
              )}
            </article>
          ))}
        </div>
      )}
    </section>
  );
}

export default async function LiveRadarPage({
  searchParams,
}: {
  searchParams: Promise<{ state?: string }>;
}) {
  const sp = await searchParams;
  const activeState = sp.state && sp.state !== 'ALL' ? sp.state.toUpperCase() : undefined;
  const { data, error } = await publicApi.getLiveRadar(activeState);

  return (
    <div className="space-y-8">
      <div className="rounded-2xl bg-gradient-to-r from-blue-700 to-blue-900 p-6 text-white">
        <p className="text-xs font-semibold uppercase tracking-wider text-blue-200">
          StudentHelper Live Radar
        </p>
        <h1 className="mt-1 text-2xl font-bold sm:text-3xl">
          Real-Time Indian Government Recruitment Radar
        </h1>
        <p className="mt-2 max-w-3xl text-sm text-blue-100">
          Live official discoveries, verified recruitments, closing-soon deadlines, results, admit cards, answer keys, and postponements. Unverified discoveries are always clearly marked DISCOVERED and never shown as officially verified vacancies.
        </p>
        <div className="mt-4 flex flex-wrap gap-2">
          {STATE_QUICK_FILTERS.map((code) => {
            const isSelected = (activeState ?? 'ALL') === code;
            return (
              <Link
                key={code}
                href={code === 'ALL' ? '/radar' : `/radar?state=${code}`}
                className={`rounded-full px-3 py-1 text-xs font-semibold transition ${
                  isSelected
                    ? 'bg-white text-blue-800'
                    : 'bg-blue-800/70 text-blue-100 hover:bg-blue-700'
                }`}
              >
                {code === 'ALL' ? 'All India' : code}
              </Link>
            );
          })}
        </div>
      </div>

      {error || !data ? (
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-5 text-sm text-amber-900">
          Live Radar backend is currently unreachable ({error ?? 'no response'}). Start the StudentHelper API to view live updates.
        </div>
      ) : (
        <>
          {data.stateActivity.length > 0 && (
            <section className="rounded-2xl border border-slate-200 bg-white p-5">
              <h2 className="text-base font-bold text-slate-900">State-Wise Recruitment Activity</h2>
              <div className="mt-3 grid gap-3 sm:grid-cols-3 md:grid-cols-5">
                {data.stateActivity.slice(0, 10).map((st) => (
                  <Link
                    key={st.stateCode}
                    href={`/radar?state=${st.stateCode}`}
                    className="rounded-xl border border-slate-200 p-3 hover:border-blue-400"
                  >
                    <p className="text-sm font-bold text-blue-800">{st.stateCode}</p>
                    <p className="mt-1 text-xs text-emerald-700">
                      {st.verifiedRecruitments} Verified
                    </p>
                    <p className="text-xs text-amber-700">{st.discoveredNotices} Discovered</p>
                  </Link>
                ))}
              </div>
            </section>
          )}

          <div className="grid gap-6 lg:grid-cols-2">
            <RadarSection
              title="Latest Published Vacancies"
              subtitle="Human-verified and published official recruitments."
              items={data.latestPublishedVacancies}
            />
            <RadarSection
              title="Closing Soon Applications"
              subtitle="Verified recruitments closing within the next 14 days."
              items={data.closingSoonApplications}
            />
            <RadarSection
              title="Latest Discovered Notices (Unverified)"
              subtitle="Fresh notices detected by official collectors — awaiting human verification."
              items={data.latestDiscoveredNotices}
            />
            <RadarSection
              title="Latest Verified Recruitments"
              subtitle="Approved by human verification officers."
              items={data.latestVerifiedRecruitments}
            />
            <RadarSection
              title="Latest Results & Merit Lists"
              subtitle="Verified examination results and cutoff releases."
              items={data.latestResults}
            />
            <RadarSection
              title="Latest Admit Cards"
              subtitle="Official hall ticket and call letter download releases."
              items={data.latestAdmitCards}
            />
            <RadarSection
              title="Recent Answer Keys"
              subtitle="Provisional and final official answer keys."
              items={data.recentAnswerKeys}
            />
            <RadarSection
              title="Exam Postponements & Important Corrections"
              subtitle="Schedule changes, deadline extensions, and corrigendums."
              items={[...data.examPostponements, ...data.importantCorrections]}
            />
          </div>
        </>
      )}
    </div>
  );
}
