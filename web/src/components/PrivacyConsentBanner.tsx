'use client';

import { useEffect, useState } from 'react';

const CONSENT_STORAGE_KEY = 'examsaathi_privacy_consent_v1';

export type ConsentChoice = 'essential_only' | 'non_personalized_ads' | 'personalized_ads';

export function PrivacyConsentBanner() {
  const [visible, setVisible] = useState(false);

  useEffect(() => {
    try {
      const existing = localStorage.getItem(CONSENT_STORAGE_KEY);
      if (!existing) setVisible(true);
    } catch {
      // Ignore storage error
    }
  }, []);

  function saveChoice(choice: ConsentChoice) {
    try {
      localStorage.setItem(
        CONSENT_STORAGE_KEY,
        JSON.stringify({ choice, updatedAtIso: new Date().toISOString() }),
      );
    } catch {
      // Ignore storage error
    }
    setVisible(false);
  }

  if (!visible) return null;

  return (
    <aside
      aria-label="Privacy and advertising consent"
      className="fixed bottom-4 left-4 right-4 z-40 mx-auto max-w-4xl rounded-2xl border border-slate-300 bg-white p-4 shadow-xl"
    >
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="text-xs text-slate-700">
          <p className="font-bold text-slate-900">Your Privacy &amp; Ad Preferences</p>
          <p className="mt-1">
            StudentHelper is free with clearly labeled ads on public feeds (never on photo/PDF tools or
            file exports). No personal certificates or document contents are ever shared with ads or
            analytics.
          </p>
        </div>
        <div className="flex shrink-0 flex-wrap gap-2">
          <button
            type="button"
            onClick={() => saveChoice('essential_only')}
            className="rounded-xl border border-slate-300 px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50"
          >
            Essential Only
          </button>
          <button
            type="button"
            onClick={() => saveChoice('non_personalized_ads')}
            className="rounded-xl border border-blue-200 bg-blue-50 px-3 py-1.5 text-xs font-semibold text-blue-800 hover:bg-blue-100"
          >
            Non-Personalized Ads
          </button>
          <button
            type="button"
            onClick={() => saveChoice('personalized_ads')}
            className="rounded-xl bg-blue-700 px-3 py-1.5 text-xs font-semibold text-white hover:bg-blue-800"
          >
            Accept
          </button>
        </div>
      </div>
    </aside>
  );
}
