'use client';

const BLOCKED_PLACEMENTS = [
  'photo',
  'signature',
  'scanner',
  'pdf',
  'export',
  'vault',
  'download',
  'official_notice',
];

export function SponsoredAdSlot({
  placementKey,
  slotId,
}: {
  placementKey: string;
  slotId?: string;
}) {
  const lower = placementKey.toLowerCase();
  if (BLOCKED_PLACEMENTS.some((tok) => lower.includes(tok))) {
    // Hard policy guard: never render ads on document tools, exports, or official notice controls
    return null;
  }

  const adsenseClient = process.env.NEXT_PUBLIC_ADSENSE_CLIENT_ID;
  if (!adsenseClient || !slotId) {
    // Do not render empty/broken ad boxes until AdSense is approved & configured
    return null;
  }

  return (
    <aside
      aria-label="Sponsored Advertisement"
      className="rounded-2xl border border-slate-200 bg-slate-50 p-4 text-xs text-slate-600"
    >
      <div className="mb-2 flex items-center justify-between">
        <span className="rounded bg-slate-200 px-2 py-0.5 text-[11px] font-semibold text-slate-700">
          Sponsored · Advertisement
        </span>
        <span className="text-[11px] text-slate-500">Not an official government notice</span>
      </div>
      <ins
        className="adsbygoogle block"
        data-ad-client={adsenseClient}
        data-ad-slot={slotId}
        data-ad-format="auto"
        data-full-width-responsive="true"
      />
    </aside>
  );
}
