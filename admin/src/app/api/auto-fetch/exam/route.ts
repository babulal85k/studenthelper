import { NextResponse } from 'next/server';
import {
  autoExtractFromInput,
  autoFetchExamDetails,
} from '@/lib/server/exam-auto-fetcher';

export const runtime = 'nodejs';

export async function POST(request: Request) {
  try {
    const contentType = request.headers.get('content-type') ?? '';

    if (contentType.includes('multipart/form-data')) {
      const formData = await request.formData();
      const file = formData.get('file');
      const sourceUrl = String(formData.get('sourceUrl') ?? '').trim() || undefined;
      const rawText = String(formData.get('rawText') ?? '').trim() || undefined;

      let pdfBuffer: Buffer | undefined;
      let fileName: string | undefined;
      if (file instanceof File && file.size > 0) {
        if (file.size > 15 * 1024 * 1024) {
          return NextResponse.json({ error: 'PDF file exceeds 15 MB limit.' }, { status: 400 });
        }
        pdfBuffer = Buffer.from(await file.arrayBuffer());
        fileName = file.name;
      }

      const details = await autoExtractFromInput({
        pdfBuffer,
        fileName,
        rawText,
        sourceUrl,
      });
      return NextResponse.json(details);
    }

    const body = (await request.json()) as {
      url?: string;
      rawText?: string;
      fallbackTitle?: string;
      fallbackAuthorityCode?: string;
    };

    if (body.rawText?.trim()) {
      const details = await autoExtractFromInput({
        rawText: body.rawText,
        sourceUrl: body.url,
        fallbackTitle: body.fallbackTitle,
        fallbackAuthorityCode: body.fallbackAuthorityCode,
      });
      return NextResponse.json(details);
    }

    const url = body.url?.trim();
    if (!url) {
      return NextResponse.json(
        { error: 'Provide an official exam URL (https://...), PDF file, or notification text.' },
        { status: 400 },
      );
    }

    const details = await autoFetchExamDetails({
      url,
      fallbackTitle: body.fallbackTitle,
      fallbackAuthorityCode: body.fallbackAuthorityCode,
    });
    return NextResponse.json(details);
  } catch (err: unknown) {
    const message = err instanceof Error ? err.message : 'Failed to auto-fetch exam details.';
    return NextResponse.json({ error: message }, { status: 400 });
  }
}
