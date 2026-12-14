import { NextResponse } from 'next/server';
import {
  OFFICIAL_PORTAL_PRESETS,
  loadOfficialAuthorities,
  scanOfficialPortals,
} from '@/lib/server/exam-auto-fetcher';

export const runtime = 'nodejs';

export async function GET() {
  return NextResponse.json({
    portals: OFFICIAL_PORTAL_PRESETS,
    authorities: loadOfficialAuthorities(),
  });
}

export async function POST(request: Request) {
  try {
    const body = (await request.json().catch(() => ({}))) as {
      portalIds?: string[];
      customUrl?: string;
    };
    const result = await scanOfficialPortals({
      portalIds: body.portalIds,
      customUrl: body.customUrl,
    });
    return NextResponse.json(result);
  } catch (err: unknown) {
    const message = err instanceof Error ? err.message : 'Failed to scan official portals.';
    return NextResponse.json({ error: message }, { status: 400 });
  }
}
