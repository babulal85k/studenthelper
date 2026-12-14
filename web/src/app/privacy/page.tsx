import type { Metadata } from 'next';

export const metadata: Metadata = {
  title: 'Privacy Policy | ExamSaathi',
  description:
    'ExamSaathi privacy policy detailing local-first encrypted document storage, zero automatic uploads, consent controls, and data export/deletion rights.',
};

export default function PrivacyPolicyPage() {
  return (
    <article className="mx-auto max-w-4xl space-y-6 rounded-2xl border border-slate-200 bg-white p-6 shadow-sm sm:p-8">
      <header className="border-b border-slate-100 pb-4">
        <h1 className="text-2xl font-bold text-slate-900 sm:text-3xl">Privacy Policy</h1>
        <p className="mt-1 text-xs text-slate-500">
          Applies to ExamSaathi Android Application and Web Portal
        </p>
      </header>

      <section className="space-y-2 text-sm text-slate-700">
        <h2 className="text-base font-bold text-slate-900">1. No Mandatory Account for Public Use</h2>
        <p>
          You can browse verified government recruitment notices, use the eligibility calculator,
          and operate the offline Photo &amp; Signature Studio, Document Scanner, and PDF
          Workstation without creating an account or submitting sensitive identity numbers.
        </p>
      </section>

      <section className="space-y-2 text-sm text-slate-700">
        <h2 className="text-base font-bold text-slate-900">
          2. Local-First Document Vault &amp; Encryption
        </h2>
        <p>
          Photographs, signatures, educational mark sheets, category certificates, and identity
          documents stored in the Android Document Vault remain on your device by default and are
          encrypted using Android Keystore-backed AES-256-GCM encryption.
        </p>
        <ul className="list-disc space-y-1 pl-5">
          <li>No automatic cloud upload of personal documents or scanned certificates.</li>
          <li>
            No document images, PDFs, OCR text, or personal certificate contents are ever sent to
            analytics or advertising networks.
          </li>
          <li>
            Any optional cloud backup or AI document operation requires explicit, per-action user
            consent.
          </li>
        </ul>
      </section>

      <section className="space-y-2 text-sm text-slate-700">
        <h2 className="text-base font-bold text-slate-900">
          3. Profile &amp; Notification Preferences
        </h2>
        <p>
          When you voluntarily enter profile fields (such as state, preferred Indian language,
          qualifications, or date of birth for eligibility checks) or opt in to deadline reminders,
          that data is used solely to personalize recruitment filters, deterministic eligibility
          evaluations, and notification scheduling.
        </p>
      </section>

      <section className="space-y-2 text-sm text-slate-700">
        <h2 className="text-base font-bold text-slate-900">4. Advertising &amp; Consent</h2>
        <p>
          ExamSaathi is free with advertisements on approved non-tool surfaces (Google AdMob on
          Android, Google AdSense on Web). Ads are disabled during document editing, scanning, PDF
          processing, and file export, and respect regional privacy and consent settings.
        </p>
      </section>

      <section className="space-y-2 text-sm text-slate-700">
        <h2 className="text-base font-bold text-slate-900">5. Data Export &amp; Account Deletion</h2>
        <p>
          Signed-in users may export their saved recruitments, profile preferences, and checklist
          data or request complete account deletion at any time. Deleting the local Document Vault
          or uninstalling the app permanently destroys local encryption keys and stored files.
        </p>
      </section>
    </article>
  );
}
