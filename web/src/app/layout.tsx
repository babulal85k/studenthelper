import type { Metadata } from 'next';
import { WebShell } from '@/components/WebShell';
import './globals.css';

export const metadata: Metadata = {
  title: {
    default: 'StudentHelper — Verified Indian Government Recruitment & Exam Assistance',
    template: '%s | StudentHelper',
  },
  description:
    'Discover verified Central and State government vacancies, eligibility rules, admit cards, results, and offline document preparation tools for Indian students.',
  manifest: '/manifest.webmanifest',
  icons: {
    icon: [
      { url: '/logo.svg', type: 'image/svg+xml' },
      { url: '/icons/icon-192.png', sizes: '192x192', type: 'image/png' },
    ],
    apple: '/icons/icon-192.png',
  },
};

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="en">
      <body>
        <WebShell>{children}</WebShell>
      </body>
    </html>
  );
}
