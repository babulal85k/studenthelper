import type { Metadata } from 'next';
import Link from 'next/link';
import { publicApi } from '@/lib/public-api';

const NOT_SPECIFIED = 'Not specified in official notice';

export async function generateMetadata({
  params,
}: {
  params: Promise<{ id: string }>;
}): Promise<Metadata> {
  const { id } = await params;
  const { data } = await publicApi.getRecruitmentById(id);
  if (!data) {
    return { title: 'Recruitment Details' };
  }
  return {
    title: `${data.title} (${data.authorityCode})`,
    description: `${data.authorityName} • Ref ${data.referenceNumber} • Closing date: ${data.closingDateIso ?? 'See official notice'}`,
  };
}

export default async function RecruitmentDetailPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const { id } = await params;
  const { data: rec, error } = await publicApi.getRecruitmentById(id);

  if (!rec) {
    return (
      <div className="space-y-4">
        <Link href="/jobs" className="text-sm font-medium text-blue-700 hover:underline">
          ← Back to Latest Jobs
        </Link>
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-6 text-sm text-amber-900">
          {error ?? 'This recruitment record could not be found or is not yet verified.'}
        </div>
      </div>
    );
  }

  const rows: Array<[string, string]> = [
    ['Authority', `${rec.authorityName} (${rec.authorityCode})`],
    ['Conducting Department', rec.conductingDepartment ?? NOT_SPECIFIED],
    ['Recruitment Level / Year', [rec.recruitmentLevel, rec.recruitmentYear].filter(Boolean).join(' • ') || NOT_SPECIFIED],
    ['Reference / Advt Number', rec.advertisementNumber ?? rec.referenceNumber],
    ['Vacancy Count', rec.vacancyCount !== null ? String(rec.vacancyCount) : NOT_SPECIFIED],
    ['Reservation Details', rec.reservationDetails ?? NOT_SPECIFIED],
    ['Educational Qualification', rec.qualificationSummary ?? NOT_SPECIFIED],
    ['Technical Qualification', rec.technicalQualification ?? NOT_SPECIFIED],
    ['Nationality', rec.nationalityReq ?? NOT_SPECIFIED],
    ['Physical Standards', rec.physicalStandards ?? NOT_SPECIFIED],
    ['Age Limit', rec.ageLimitSummary ?? NOT_SPECIFIED],
    ['Category Relaxations', rec.categoryRelaxationsSummary ?? NOT_SPECIFIED],
    ['Application Fees', rec.applicationFeeSummary ?? NOT_SPECIFIED],
    ['Application Mode', rec.applicationMethod ?? NOT_SPECIFIED],
    ['Required Documents', rec.requiredDocuments?.length ? rec.requiredDocuments.join(', ') : NOT_SPECIFIED],
    ['Opening Date', rec.openingDateIso ?? NOT_SPECIFIED],
    ['Closing Date', rec.closingDateIso ?? NOT_SPECIFIED],
    ['Exam Date', rec.examDateIso ?? NOT_SPECIFIED],
    ['Admit Card Date', rec.admitCardDateIso ?? NOT_SPECIFIED],
    ['Result Date', rec.resultDateIso ?? NOT_SPECIFIED],
    [
      'Selection Procedure',
      rec.selectionProcedure.length ? rec.selectionProcedure.join(' → ') : NOT_SPECIFIED,
    ],
    ['Salary Information', rec.salarySummary ?? NOT_SPECIFIED],
    ['Lifecycle Status', rec.lifecycleBadge ?? rec.verificationStatus],
    ['Last Verified Date', rec.lastVerifiedAtIso ?? NOT_SPECIFIED],
    [
      'Revision History',
      `v${rec.revisionNumber}${rec.revisionNotes ? ` — ${rec.revisionNotes}` : ''}`,
    ],
  ];

  return (
    <div className="space-y-6">
      <Link href="/jobs" className="text-sm font-medium text-blue-700 hover:underline">
        ← Back to Latest Jobs
      </Link>

      <header className="rounded-2xl border border-slate-200 bg-white p-6">
        <span className="inline-block rounded-full bg-emerald-100 px-3 py-0.5 text-xs font-semibold text-emerald-800">
          {rec.verificationStatus}
        </span>
        <h1 className="mt-2 text-2xl font-bold text-slate-900">{rec.title}</h1>
        <p className="mt-1 text-sm text-blue-700">
          {rec.authorityName} • Reference: {rec.referenceNumber}
        </p>

        <div className="mt-5 flex flex-wrap gap-3">
          {rec.officialNotificationUrl && (
            <a
              href={rec.officialNotificationUrl}
              target="_blank"
              rel="noreferrer"
              className="rounded-lg border border-blue-700 px-4 py-2 text-sm font-semibold text-blue-700 hover:bg-blue-50"
            >
              Open Official Notification
            </a>
          )}
          {rec.officialApplicationUrl && (
            <a
              href={rec.officialApplicationUrl}
              target="_blank"
              rel="noreferrer"
              className="rounded-lg bg-blue-700 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-800"
            >
              Open Official Application Portal
            </a>
          )}
        </div>
      </header>

      <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
        <dl className="divide-y divide-slate-100">
          {rows.map(([label, value]) => (
            <div key={label} className="grid grid-cols-1 gap-1 px-6 py-4 sm:grid-cols-3">
              <dt className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                {label}
              </dt>
              <dd className="text-sm text-slate-900 sm:col-span-2">{value}</dd>
            </div>
          ))}
        </dl>
      </section>

      {rec.examPatterns && rec.examPatterns.length > 0 && (
        <section className="rounded-2xl border border-slate-200 bg-white p-6">
          <h2 className="text-base font-bold text-slate-900">Examination Pattern</h2>
          <div className="mt-3 space-y-3">
            {rec.examPatterns.map((p) => (
              <div key={p.id} className="rounded-xl border border-slate-100 bg-slate-50 p-4 text-sm">
                <p className="font-semibold text-slate-900">
                  {p.stageName} {p.examMode ? `(${p.examMode})` : ''}
                </p>
                <p className="mt-1 text-xs text-slate-600">
                  Questions: {p.numberOfQuestions ?? 'Not announced'} • Max Marks:{' '}
                  {p.maxMarks ?? 'Not announced'} • Duration:{' '}
                  {p.durationMinutes ? `${p.durationMinutes} min` : 'Not announced'} • Negative
                  Marking: {p.negativeMarking ?? 'Not confirmed'}
                </p>
                {p.languageOptions.length > 0 && (
                  <p className="mt-1 text-xs text-slate-500">
                    Languages: {p.languageOptions.join(', ')}
                  </p>
                )}
              </div>
            ))}
          </div>
        </section>
      )}

      {rec.examSyllabi && rec.examSyllabi.length > 0 && (
        <section className="rounded-2xl border border-slate-200 bg-white p-6">
          <h2 className="text-base font-bold text-slate-900">Subject-wise Syllabus</h2>
          <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2">
            {rec.examSyllabi.map((s) => (
              <div key={s.id} className="rounded-xl border border-slate-100 bg-slate-50 p-4">
                <p className="text-sm font-semibold text-slate-900">{s.subjectName}</p>
                <p className="mt-1 text-xs text-slate-600">
                  {s.topics.length > 0 ? s.topics.join(', ') : 'See official syllabus PDF'}
                </p>
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
