import type { Metadata } from 'next';
import { AdminShell } from '@/components/AdminShell';
import { FirebaseAdminProvider } from '@/components/FirebaseAdminProvider';
import './globals.css';

export const metadata: Metadata = {
  title: 'STUDENTHELPER ADMIN — Firebase Control Center',
  description:
    'StudentHelper Firebase Admin Console for Verified Government Recruitments, Notices, Exam Calendar, and Live Radar',
  icons: {
    icon: '/logo.svg',
  },
};

export default function AdminLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="en">
      <body className="min-h-screen bg-slate-50 text-slate-900 antialiased">
        <FirebaseAdminProvider>
          <AdminShell>{children}</AdminShell>
        </FirebaseAdminProvider>
      </body>
    </html>
  );
}
