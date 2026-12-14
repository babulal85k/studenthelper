'use client';

import { useEffect, useState } from 'react';
import languagesJson from '../../../shared/constants/languages.json';

const STORAGE_KEY = 'examsaathi_web_lang';

export function LocaleSwitcher() {
  const [lang, setLang] = useState('en');

  useEffect(() => {
    try {
      const saved = localStorage.getItem(STORAGE_KEY);
      if (saved) applyLocale(saved);
    } catch {
      // Ignore storage error
    }
  }, []);

  function applyLocale(code: string) {
    setLang(code);
    const entry = languagesJson.find((l) => l.code === code) ?? languagesJson[0];
    if (typeof document !== 'undefined') {
      document.documentElement.lang = entry.code;
      document.documentElement.dir = entry.isRtl ? 'rtl' : 'ltr';
    }
    try {
      localStorage.setItem(STORAGE_KEY, entry.code);
    } catch {
      // Ignore storage error
    }
  }

  return (
    <label className="inline-flex items-center gap-1.5 text-xs text-slate-600">
      <span className="sr-only">Select Language</span>
      <select
        aria-label="Select Language"
        value={lang}
        onChange={(e) => applyLocale(e.target.value)}
        className="rounded-lg border border-slate-200 bg-slate-50 px-2 py-1 text-xs font-medium text-slate-800"
      >
        {languagesJson.map((item) => (
          <option key={item.code} value={item.code}>
            {item.nativeName} ({item.englishName})
          </option>
        ))}
      </select>
    </label>
  );
}
