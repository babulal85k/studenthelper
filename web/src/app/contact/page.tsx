import type { Metadata } from 'next';
import Link from 'next/link';

export const metadata: Metadata = {
  title: 'Contact & Support | ExamSaathi',
  description:
    'Report recruitment notice corrections, broken official links, translation issues, or privacy and account support requests to ExamSaathi.',
};

const SUPPORT_CHANNELS = [
  {
    title: 'Report a Recruitment Correction or Corrigendum',
    description:
      'Found an updated closing date, revised vacancy count, or broken official notification PDF link? Include the recruitment reference number and official authority URL so our Verification Officers can review and publish a logged revision.',
  },
  {
    title: 'Translation Accuracy Feedback',
    description:
      'Help us improve regional language translations across Hindi, Chhattisgarhi, Marathi, Gujarati, Punjabi, Bengali, Odia, Assamese, Urdu, Tamil, Telugu, Kannada, and Malayalam.',
  },
  {
    title: 'Document Tools & Accessibility Support',
    description:
      'Share your device model, Android version, and the target recruitment preset if a photo, signature, scanner, or PDF export did not meet portal requirements.',
  },
  {
    title: 'Privacy, Data Export & Account Deletion',
    description:
      'For questions regarding local encryption, consent preferences, data export, or account removal, submit a privacy ticket through the support channel.',
  },
];

export default function ContactPage() {
  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <header className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm sm:p-8">
        <h1 className="text-2xl font-bold text-slate-900 sm:text-3xl">Contact &amp; Support</h1>
        <p className="mt-2 text-sm text-slate-600">
          Reach the ExamSaathi verification and student support team for recruitment corrections,
          translation reviews, or technical assistance.
        </p>
      </header>

      <div className="grid gap-4 sm:grid-cols-2">
        {SUPPORT_CHANNELS.map((item) => (
          <section
            key={item.title}
            className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm"
          >
            <h2 className="text-base font-bold text-slate-900">{item.title}</h2>
            <p className="mt-2 text-sm text-slate-600">{item.description}</p>
          </section>
        ))}
      </div>

      <section className="rounded-2xl border border-blue-100 bg-blue-50 p-5 text-sm text-blue-900">
        <p className="font-semibold">Need official application status help?</p>
        <p className="mt-1 text-xs sm:text-sm">
          ExamSaathi does not process applications, fees, or admit cards. For application form
          submission errors or payment issues, always contact the official recruiting authority
          listed in our{' '}
          <Link href="/authorities" className="font-semibold underline">
            Authorities Directory
          </Link>
          .
        </p>
      </section>
    </div>
  );
}
