import Link from 'next/link';
import { LocaleSwitcher } from './LocaleSwitcher';
import { PrivacyConsentBanner } from './PrivacyConsentBanner';

const NAV_LINKS = [
  { href: '/', label: 'Home' },
  { href: '/radar', label: 'Live Radar' },
  { href: '/jobs', label: 'Jobs' },
  { href: '/admit-cards', label: 'Admit Cards' },
  { href: '/results', label: 'Results' },
  { href: '/answer-keys', label: 'Answer Keys' },
  { href: '/calendar', label: 'Calendar' },
  { href: '/news', label: 'News' },
  { href: '/eligibility', label: 'Eligibility' },
  { href: '/assistant', label: 'AI Assistant' },
  { href: '/photo-tools', label: 'Tools' },
  { href: '/dashboard', label: 'Dashboard' },
];

export function WebShell({ children }: { children: React.ReactNode }) {
  return (
    <div className="flex min-h-screen flex-col bg-slate-50 text-slate-900">
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:absolute focus:left-4 focus:top-4 focus:z-50 focus:rounded-lg focus:bg-blue-700 focus:px-4 focus:py-2 focus:text-white"
      >
        Skip to main content
      </a>

      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-4 px-4 py-4">
          <div className="flex items-center gap-3">
            <Link href="/" className="flex items-center gap-2.5 text-xl font-bold text-blue-700">
              <img src="/logo.svg" alt="StudentHelper logo" className="h-8 w-8 rounded-lg" />
              <span>StudentHelper</span>
            </Link>
            <LocaleSwitcher />
          </div>

          <nav aria-label="Primary navigation" className="flex flex-wrap items-center gap-4 text-sm font-medium">
            {NAV_LINKS.map((link) => (
              <Link
                key={link.href}
                href={link.href}
                className="rounded-lg px-2.5 py-1.5 text-slate-700 hover:bg-blue-50 hover:text-blue-700"
              >
                {link.label}
              </Link>
            ))}
          </nav>
        </div>
      </header>

      <main id="main-content" className="mx-auto w-full max-w-6xl flex-1 px-4 py-8">
        {children}
      </main>

      <footer className="border-t border-slate-200 bg-white">
        <div className="mx-auto flex max-w-6xl flex-col gap-4 px-4 py-6 text-xs text-slate-600 sm:flex-row sm:items-center sm:justify-between">
          <p>
            StudentHelper is an informational assistance platform. Always verify rules and deadlines
            on the official recruiting authority website.
          </p>
          <div className="flex flex-wrap gap-4 font-medium">
            <Link href="/privacy" className="hover:text-blue-700">
              Privacy Policy
            </Link>
            <Link href="/terms" className="hover:text-blue-700">
              Terms
            </Link>
            <Link href="/contact" className="hover:text-blue-700">
              Contact &amp; Support
            </Link>
          </div>
        </div>
      </footer>

      <PrivacyConsentBanner />
    </div>
  );
}
