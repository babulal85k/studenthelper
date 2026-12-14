'use client';

import { useEffect, useState } from 'react';

interface LocalWebProfile {
  fullName: string;
  dateOfBirthIso: string;
  domicileStateCode: string;
  preferredLanguage: string;
  highestQualification: string;
  category: string;
  notificationsEnabled: boolean;
}

const PROFILE_KEY = 'examsaathi_web_profile_v1';

const EMPTY_PROFILE: LocalWebProfile = {
  fullName: '',
  dateOfBirthIso: '',
  domicileStateCode: '',
  preferredLanguage: 'en',
  highestQualification: '',
  category: '',
  notificationsEnabled: true,
};

export default function WebProfilePage() {
  const [profile, setProfile] = useState<LocalWebProfile>(EMPTY_PROFILE);
  const [savedNotice, setSavedNotice] = useState<string | null>(null);

  useEffect(() => {
    try {
      const raw = localStorage.getItem(PROFILE_KEY);
      if (raw) setProfile({ ...EMPTY_PROFILE, ...(JSON.parse(raw) as Partial<LocalWebProfile>) });
    } catch {
      // Ignore storage error
    }
  }, []);

  function handleSave(e: React.FormEvent) {
    e.preventDefault();
    try {
      localStorage.setItem(PROFILE_KEY, JSON.stringify(profile));
      setSavedNotice('Profile saved locally in this browser. No data was uploaded.');
    } catch {
      setSavedNotice('Unable to save to browser storage.');
    }
  }

  function handleExport() {
    const blob = new Blob([JSON.stringify(profile, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'examsaathi-profile-export.json';
    a.click();
    URL.revokeObjectURL(url);
  }

  function handleClear() {
    localStorage.removeItem(PROFILE_KEY);
    setProfile(EMPTY_PROFILE);
    setSavedNotice('Local profile cleared.');
  }

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <header className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
        <h1 className="text-2xl font-bold text-slate-900">Student Profile (Local-First)</h1>
        <p className="mt-1 text-sm text-slate-600">
          Store your education, state, and optional category locally to speed up eligibility checks.
          Sensitive certificates stay encrypted exclusively in the Android Keystore Document Vault.
        </p>
      </header>

      <form onSubmit={handleSave} className="space-y-4 rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
        <label className="block text-xs font-semibold text-slate-700">
          Full Name
          <input
            value={profile.fullName}
            onChange={(e) => setProfile({ ...profile, fullName: e.target.value })}
            className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
          />
        </label>
        <div className="grid gap-4 sm:grid-cols-2">
          <label className="block text-xs font-semibold text-slate-700">
            Date of Birth
            <input
              type="date"
              value={profile.dateOfBirthIso}
              onChange={(e) => setProfile({ ...profile, dateOfBirthIso: e.target.value })}
              className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </label>
          <label className="block text-xs font-semibold text-slate-700">
            Domicile State Code (e.g. CG, UP, MH)
            <input
              value={profile.domicileStateCode}
              onChange={(e) => setProfile({ ...profile, domicileStateCode: e.target.value.toUpperCase() })}
              className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </label>
        </div>
        <div className="grid gap-4 sm:grid-cols-2">
          <label className="block text-xs font-semibold text-slate-700">
            Highest Education
            <input
              value={profile.highestQualification}
              onChange={(e) => setProfile({ ...profile, highestQualification: e.target.value })}
              placeholder="Graduate, 12th Pass, B.Tech"
              className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </label>
          <label className="block text-xs font-semibold text-slate-700">
            Voluntary Category
            <select
              value={profile.category}
              onChange={(e) => setProfile({ ...profile, category: e.target.value })}
              className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            >
              <option value="">Prefer not to say</option>
              <option value="GENERAL">General</option>
              <option value="OBC_NCL">OBC (NCL)</option>
              <option value="SC">SC</option>
              <option value="ST">ST</option>
              <option value="EWS">EWS</option>
              <option value="PWBD">PwBD</option>
              <option value="EX_SERVICEMEN">Ex-Servicemen</option>
            </select>
          </label>
        </div>

        <div className="flex flex-wrap gap-3 pt-2">
          <button
            type="submit"
            className="rounded-xl bg-blue-700 px-5 py-2 text-sm font-semibold text-white hover:bg-blue-800"
          >
            Save Locally
          </button>
          <button
            type="button"
            onClick={handleExport}
            className="rounded-xl border border-slate-300 px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
          >
            Export JSON
          </button>
          <button
            type="button"
            onClick={handleClear}
            className="rounded-xl border border-rose-200 px-4 py-2 text-sm font-semibold text-rose-700 hover:bg-rose-50"
          >
            Clear Local Profile
          </button>
        </div>

        {savedNotice && <p className="text-xs font-medium text-emerald-700">{savedNotice}</p>}
      </form>
    </div>
  );
}
