import type { Metadata } from 'next';
import Link from 'next/link';

export const metadata: Metadata = {
  title: 'Photo, Signature & PDF Tools | ExamSaathi',
  description:
    'Offline-first photograph resizing, signature cleanup, CameraX document scanning with Indian language OCR, and PDF workstation for Indian government exam applications.',
};

const TOOL_SUITES = [
  {
    title: 'Photo & Signature Studio',
    badge: '100% Offline on Android',
    description:
      'Prepare passport photographs and signatures to exact authority specifications without uploading private photos to third-party servers.',
    features: [
      'Camera and gallery import with automatic EXIF orientation handling',
      'Crop, aspect ratio lock, rotation, pixel dimension control (px / DPI)',
      'Exact KB file-size compression for JPEG, PNG, and WebP with output verification',
      'Signature cleanup, brightness, contrast, grayscale, and on-device background replacement',
      'Dual operating modes: Custom dimensions or Official Recruitment Preset loaded from verified notifications',
      'Batch processing with original-file preservation (never overwrites source files)',
    ],
  },
  {
    title: 'Document Scanner & OCR',
    badge: 'Local CameraX + ML Kit',
    description:
      'Scan mark sheets, caste/domicile certificates, and ID proofs locally with automatic edge detection and perspective correction.',
    features: [
      'Real-time document boundary detection with auto-capture and manual corner adjustment',
      '4-corner perspective correction, shadow illumination removal, grayscale, B&W, and color boost',
      'On-device OCR supporting English and Devanagari/Indian scripts',
      'Multi-page capture with direct PDF or JPG export',
      'Zero automatic cloud uploads of certificates',
    ],
  },
  {
    title: 'PDF Workstation',
    badge: 'Offline PDF Engine',
    description:
      'Merge, split, compress, reorder, rotate, and convert application documents safely on your device.',
    features: [
      'JPG/PNG to PDF and PDF to JPG/PNG conversion',
      'Merge multiple PDFs, split ranges, extract, delete, reorder, and rotate pages',
      'Compression, standard A4/Letter/Legal page sizing, and page numbering',
      'Malformed and oversized document safeguards without altering original files',
    ],
  },
];

export default function PhotoToolsPage() {
  return (
    <div className="space-y-8">
      <section className="rounded-2xl border border-blue-100 bg-white p-6 shadow-sm sm:p-8">
        <span className="inline-block rounded-full bg-blue-50 px-3 py-1 text-xs font-semibold text-blue-700">
          Offline Document Preparation Suite
        </span>
        <h1 className="mt-3 text-2xl font-bold text-slate-900 sm:text-3xl">
          Photo, Signature, Scanner &amp; PDF Tools
        </h1>
        <p className="mt-2 max-w-3xl text-sm text-slate-600 sm:text-base">
          Indian recruitment portals enforce strict pixel dimensions, aspect ratios, and KB limits.
          ExamSaathi runs all image editing, certificate scanning, OCR, and PDF processing locally
          on your Android device with no account required and zero advertisements during editing,
          scanning, or file export.
        </p>
        <div className="mt-5 flex flex-wrap gap-3">
          <Link
            href="/jobs"
            className="rounded-xl bg-blue-700 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-800"
          >
            Browse Verified Recruitments
          </Link>
          <Link
            href="/privacy"
            className="rounded-xl border border-slate-300 bg-white px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
          >
            Read Local-First Privacy Guarantee
          </Link>
        </div>
      </section>

      <div className="grid gap-6 lg:grid-cols-3">
        {TOOL_SUITES.map((suite) => (
          <article
            key={suite.title}
            className="flex flex-col rounded-2xl border border-slate-200 bg-white p-6 shadow-sm"
          >
            <div className="flex items-center justify-between gap-2">
              <h2 className="text-lg font-bold text-slate-900">{suite.title}</h2>
            </div>
            <span className="mt-2 w-fit rounded-md bg-emerald-50 px-2.5 py-0.5 text-xs font-semibold text-emerald-700">
              {suite.badge}
            </span>
            <p className="mt-3 text-sm text-slate-600">{suite.description}</p>
            <ul className="mt-4 list-disc space-y-2 pl-5 text-xs text-slate-700">
              {suite.features.map((feat) => (
                <li key={feat}>{feat}</li>
              ))}
            </ul>
          </article>
        ))}
      </div>

      <section className="rounded-2xl border border-amber-200 bg-amber-50 p-5 text-sm text-amber-900">
        <h2 className="font-semibold">Ad-Free Productivity Commitment</h2>
        <p className="mt-1 text-xs sm:text-sm">
          ExamSaathi never displays ads inside the Photo &amp; Signature Studio, Document Scanner,
          PDF Workstation, or on file save/export actions, and never disguises advertisements as
          official notices or download controls.
        </p>
      </section>
    </div>
  );
}
