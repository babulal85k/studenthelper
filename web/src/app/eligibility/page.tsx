'use client';

import { useState } from 'react';
import {
  EligibilityCheckResponse,
  evaluateEligibilityLocally,
  QualificationLevel,
  ReservationCategory,
} from '@/lib/eligibility-engine';

const API_BASE =
  process.env.NEXT_PUBLIC_API_BASE_URL?.replace(/\/$/, '') ?? 'http://localhost:4000/api/v1';

export default function EligibilityCheckerPage() {
  const [dob, setDob] = useState('2000-08-15');
  const [qualification, setQualification] = useState('Graduate');
  const [category, setCategory] = useState<string>('');
  const [domicile, setDomicile] = useState('CG');
  const [marks, setMarks] = useState('65');

  const [cutoffDate, setCutoffDate] = useState('2026-08-01');
  const [minAge, setMinAge] = useState('18');
  const [maxAge, setMaxAge] = useState('30');
  const [requiredLevel, setRequiredLevel] = useState<QualificationLevel>('GRADUATE');
  const [minMarks, setMinMarks] = useState('');
  const [requiredState, setRequiredState] = useState('IN');

  const [result, setResult] = useState<EligibilityCheckResponse | null>(null);
  const [sourceMode, setSourceMode] = useState<'api' | 'local' | null>(null);
  const [loading, setLoading] = useState(false);

  async function handleEvaluate(e: React.FormEvent) {
    e.preventDefault();
    setLoading(true);
    const payload = {
      dateOfBirthIso: dob || undefined,
      highestQualification: qualification || undefined,
      category: (category || undefined) as ReservationCategory | undefined,
      domicileStateCode: domicile || undefined,
      marksPercentage: marks ? Number(marks) : undefined,
      customRules: {
        cutoffDateIso: cutoffDate || undefined,
        minAgeYears: minAge ? Number(minAge) : undefined,
        maxAgeYears: maxAge ? Number(maxAge) : undefined,
        categoryAgeRelaxations: { OBC_NCL: 3, SC: 5, ST: 5, PWBD: 10, EX_SERVICEMEN: 5 },
        requiredQualificationLevel: requiredLevel,
        minMarksPercentage: minMarks ? Number(minMarks) : undefined,
        requiredDomicileStates: requiredState && requiredState !== 'IN' ? [requiredState] : [],
      },
    };

    try {
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), 3000);
      const res = await fetch(`${API_BASE}/eligibility/evaluate`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload),
        signal: controller.signal,
      });
      clearTimeout(timer);
      if (res.ok) {
        setResult((await res.json()) as EligibilityCheckResponse);
        setSourceMode('api');
        setLoading(false);
        return;
      }
    } catch {
      // Fallback to identical deterministic local engine
    }

    setResult(evaluateEligibilityLocally(payload));
    setSourceMode('local');
    setLoading(false);
  }

  return (
    <div className="space-y-6">
      <header className="rounded-2xl border border-blue-100 bg-white p-6 shadow-sm">
        <span className="inline-block rounded-full bg-blue-50 px-3 py-1 text-xs font-semibold text-blue-700">
          Deterministic Rules Engine (Non-AI)
        </span>
        <h1 className="mt-2 text-2xl font-bold text-slate-900">Eligibility Checker</h1>
        <p className="mt-1 text-sm text-slate-600">
          Calculate exact age as of the official cutoff date, apply voluntary category age
          relaxations, and check education, marks, and state domicile rules deterministically.
        </p>
      </header>

      <form
        onSubmit={handleEvaluate}
        className="grid gap-6 rounded-2xl border border-slate-200 bg-white p-6 shadow-sm lg:grid-cols-2"
      >
        <div className="space-y-4">
          <h2 className="text-base font-bold text-slate-900">Your Details (Optional / Local)</h2>
          <label className="block text-xs font-semibold text-slate-700">
            Date of Birth (YYYY-MM-DD)
            <input
              type="date"
              value={dob}
              onChange={(e) => setDob(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </label>
          <label className="block text-xs font-semibold text-slate-700">
            Highest Qualification
            <input
              value={qualification}
              onChange={(e) => setQualification(e.target.value)}
              placeholder="e.g. Graduate, 12th Pass, B.Tech"
              className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </label>
          <label className="block text-xs font-semibold text-slate-700">
            Category (Voluntary — for age relaxation only)
            <select
              value={category}
              onChange={(e) => setCategory(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            >
              <option value="">Prefer not to say</option>
              <option value="GENERAL">General</option>
              <option value="OBC_NCL">OBC (NCL) (+3 yrs typical)</option>
              <option value="SC">SC (+5 yrs typical)</option>
              <option value="ST">ST (+5 yrs typical)</option>
              <option value="EWS">EWS</option>
              <option value="PWBD">PwBD (+10 yrs typical)</option>
              <option value="EX_SERVICEMEN">Ex-Servicemen (+5 yrs typical)</option>
            </select>
          </label>
          <div className="grid grid-cols-2 gap-3">
            <label className="block text-xs font-semibold text-slate-700">
              Domicile State Code
              <input
                value={domicile}
                onChange={(e) => setDomicile(e.target.value.toUpperCase())}
                placeholder="e.g. CG, UP, MH"
                className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </label>
            <label className="block text-xs font-semibold text-slate-700">
              Qualifying Marks %
              <input
                type="number"
                step="0.1"
                value={marks}
                onChange={(e) => setMarks(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </label>
          </div>
        </div>

        <div className="space-y-4">
          <h2 className="text-base font-bold text-slate-900">Notification Rule Parameters</h2>
          <label className="block text-xs font-semibold text-slate-700">
            Official Age Cutoff Date
            <input
              type="date"
              value={cutoffDate}
              onChange={(e) => setCutoffDate(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </label>
          <div className="grid grid-cols-2 gap-3">
            <label className="block text-xs font-semibold text-slate-700">
              Min Age (yrs)
              <input
                type="number"
                value={minAge}
                onChange={(e) => setMinAge(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </label>
            <label className="block text-xs font-semibold text-slate-700">
              Base Max Age (yrs)
              <input
                type="number"
                value={maxAge}
                onChange={(e) => setMaxAge(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </label>
          </div>
          <label className="block text-xs font-semibold text-slate-700">
            Required Qualification Level
            <select
              value={requiredLevel}
              onChange={(e) => setRequiredLevel(e.target.value as QualificationLevel)}
              className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            >
              <option value="CLASS_10">10th / Matriculation</option>
              <option value="CLASS_12">12th / Higher Secondary</option>
              <option value="ITI_DIPLOMA">ITI / Diploma</option>
              <option value="GRADUATE">Graduate / Bachelor&apos;s Degree</option>
              <option value="POST_GRADUATE">Post Graduate / Master&apos;s Degree</option>
              <option value="DOCTORATE">Ph.D. / Doctorate</option>
            </select>
          </label>
          <div className="grid grid-cols-2 gap-3">
            <label className="block text-xs font-semibold text-slate-700">
              Required Min Marks % (optional)
              <input
                type="number"
                step="0.1"
                value={minMarks}
                onChange={(e) => setMinMarks(e.target.value)}
                placeholder="e.g. 55"
                className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </label>
            <label className="block text-xs font-semibold text-slate-700">
              State Domicile Required (IN = All India)
              <input
                value={requiredState}
                onChange={(e) => setRequiredState(e.target.value.toUpperCase())}
                className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </label>
          </div>

          <button
            type="submit"
            disabled={loading}
            className="w-full rounded-xl bg-blue-700 px-4 py-2.5 text-sm font-semibold text-white hover:bg-blue-800 disabled:opacity-50"
          >
            {loading ? 'Evaluating...' : 'Evaluate Eligibility'}
          </button>
        </div>
      </form>

      {result && (
        <section
          className={`rounded-2xl border p-6 shadow-sm ${
            result.decision === 'ELIGIBLE'
              ? 'border-emerald-200 bg-emerald-50'
              : result.decision === 'NOT_ELIGIBLE'
                ? 'border-rose-200 bg-rose-50'
                : 'border-amber-200 bg-amber-50'
          }`}
        >
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-lg font-bold text-slate-900">
              Result: {result.decision.replace('_', ' ')}
            </h2>
            <span className="rounded-full bg-white/80 px-2.5 py-0.5 text-xs font-semibold text-slate-700">
              Evaluated via {sourceMode === 'api' ? 'ExamSaathi Backend Engine' : 'Local Deterministic Engine'}
            </span>
          </div>

          {result.cutoffDateIso && (
            <p className="mt-1 text-xs font-medium text-slate-700">
              Cutoff Date Applied: {result.cutoffDateIso}
            </p>
          )}

          <ul className="mt-4 space-y-2 text-sm">
            {result.rulesEvaluated.map((rule) => (
              <li
                key={`${rule.ruleName}-${rule.explanation}`}
                className="rounded-xl bg-white/80 px-3.5 py-2.5 text-slate-800"
              >
                <span className="font-bold">
                  [{rule.passed === true ? 'PASS' : rule.passed === false ? 'FAIL' : 'VERIFY'}] {rule.ruleName}:{' '}
                </span>
                {rule.explanation}
              </li>
            ))}
          </ul>

          {result.missingInformation.length > 0 && (
            <p className="mt-3 text-xs font-semibold text-amber-900">
              Missing / Needs Verification: {result.missingInformation.join(', ')}
            </p>
          )}

          <p className="mt-4 text-xs text-slate-600">{result.disclaimer}</p>
        </section>
      )}
    </div>
  );
}
