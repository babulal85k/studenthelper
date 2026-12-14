import { Injectable } from '@nestjs/common';
import { createRequire } from 'module';

export interface ExtractedPdfPage {
  pageNumber: number;
  text: string;
  charCount: number;
}

export interface ExtractedPdfTable {
  pageNumber: number;
  rows: string[][];
}

export interface PdfExtractionResult {
  pageCount: number;
  pages: ExtractedPdfPage[];
  fullText: string;
  tables: ExtractedPdfTable[];
  detectedLanguage: string;
  needsOcr: boolean;
  avgCharsPerPage: number;
}

interface PositionedSpan {
  str: string;
  x: number;
  y: number;
}

const OCR_TEXT_DENSITY_THRESHOLD = 40;

/**
 * Multi-page PDF text & table extractor backed by Mozilla pdfjs-dist (Apache-2.0).
 * Preserves exact page numbers for evidence tracing, reconstructs tabular rows by
 * text coordinates, detects Indian scripts, and flags scanned PDFs as needsOcr=true.
 */
@Injectable()
export class PdfExtractorService {
  async extractFromBuffer(pdfBuffer: Buffer): Promise<PdfExtractionResult> {
    type PdfJsModule = {
      getDocument: (params: Record<string, unknown>) => {
        promise: Promise<{
          numPages: number;
          getPage: (n: number) => Promise<{
            getTextContent: () => Promise<{
              items: Array<{ str?: string; transform?: number[] }>;
            }>;
          }>;
          destroy: () => Promise<void>;
        }>;
      };
    };

    let pdfjs: PdfJsModule;
    try {
      // Native Node 22 require(esm) — works in both NestJS CJS runtime and Jest VM without experimental flags
      const nodeRequire = createRequire(__filename);
      pdfjs = nodeRequire('pdfjs-dist/legacy/build/pdf.mjs') as PdfJsModule;
    } catch {
      const dynamicImport = new Function('specifier', 'return import(specifier)') as (
        specifier: string,
      ) => Promise<PdfJsModule>;
      pdfjs = await dynamicImport('pdfjs-dist/legacy/build/pdf.mjs');
    }

    const loadingTask = pdfjs.getDocument({
      data: new Uint8Array(pdfBuffer),
      useSystemFonts: true,
      isEvalSupported: false,
      disableFontFace: true,
      verbosity: 0,
    });

    const doc = await loadingTask.promise;
    const pages: ExtractedPdfPage[] = [];
    const tables: ExtractedPdfTable[] = [];

    try {
      for (let pageNum = 1; pageNum <= doc.numPages; pageNum++) {
        const page = await doc.getPage(pageNum);
        const textContent = await page.getTextContent();

        const spans: PositionedSpan[] = [];
        for (const item of textContent.items) {
          const text = (item.str ?? '').trim();
          if (!text) continue;
          const x = item.transform?.[4] ?? 0;
          const y = item.transform?.[5] ?? 0;
          spans.push({ str: text, x, y });
        }

        const lines = groupSpansIntoLines(spans);
        const pageText = lines.map((cols) => cols.join('   ')).join('\n').trim();

        pages.push({
          pageNumber: pageNum,
          text: pageText,
          charCount: pageText.length,
        });

        const pageTables = extractTablesFromLines(lines, pageNum);
        tables.push(...pageTables);
      }
    } finally {
      await doc.destroy();
    }

    const fullText = pages
      .map((p) => `--- PAGE ${p.pageNumber} ---\n${p.text}`)
      .join('\n\n')
      .trim();

    const totalChars = pages.reduce((acc, p) => acc + p.charCount, 0);
    const avgCharsPerPage = doc.numPages > 0 ? Math.round(totalChars / doc.numPages) : 0;
    const needsOcr = avgCharsPerPage < OCR_TEXT_DENSITY_THRESHOLD;
    const detectedLanguage = detectDocumentLanguage(fullText);

    return {
      pageCount: doc.numPages,
      pages,
      fullText,
      tables,
      detectedLanguage,
      needsOcr,
      avgCharsPerPage,
    };
  }
}

export function groupSpansIntoLines(spans: PositionedSpan[]): string[][] {
  if (spans.length === 0) return [];

  // Sort top-to-bottom (higher Y first in PDF coordinates), then left-to-right (lower X first)
  const sorted = [...spans].sort((a, b) => {
    if (Math.abs(b.y - a.y) > 4) return b.y - a.y;
    return a.x - b.x;
  });

  const rows: PositionedSpan[][] = [];
  for (const span of sorted) {
    const lastRow = rows[rows.length - 1];
    if (lastRow && Math.abs(lastRow[0].y - span.y) <= 4) {
      lastRow.push(span);
    } else {
      rows.push([span]);
    }
  }

  return rows.map((row) => {
    row.sort((a, b) => a.x - b.x);
    const cells: string[] = [];
    let currentCell = row[0].str;
    let prevX = row[0].x;
    let prevLen = row[0].str.length;

    for (let i = 1; i < row.length; i++) {
      const span = row[i];
      const estimatedEnd = prevX + prevLen * 4.5;
      const gap = span.x - estimatedEnd;
      if (gap >= 16) {
        cells.push(currentCell.trim());
        currentCell = span.str;
      } else {
        currentCell = `${currentCell} ${span.str}`;
      }
      prevX = span.x;
      prevLen = span.str.length;
    }
    cells.push(currentCell.trim());
    return cells;
  });
}

function extractTablesFromLines(lines: string[][], pageNumber: number): ExtractedPdfTable[] {
  const tables: ExtractedPdfTable[] = [];
  let currentBlock: string[][] = [];

  for (const cols of lines) {
    if (cols.length >= 2) {
      currentBlock.push(cols);
    } else {
      if (currentBlock.length >= 2) {
        tables.push({ pageNumber, rows: currentBlock });
      }
      currentBlock = [];
    }
  }
  if (currentBlock.length >= 2) {
    tables.push({ pageNumber, rows: currentBlock });
  }
  return tables;
}

export function detectDocumentLanguage(text: string): string {
  if (!text || text.trim().length < 10) return 'unknown';

  const scripts: Array<{ code: string; regex: RegExp }> = [
    { code: 'hi', regex: /[\u0900-\u097F]/g }, // Devanagari (Hindi / Marathi / Chhattisgarhi)
    { code: 'bn', regex: /[\u0980-\u09FF]/g }, // Bengali / Assamese
    { code: 'pa', regex: /[\u0A00-\u0A7F]/g }, // Gurmukhi (Punjabi)
    { code: 'gu', regex: /[\u0A80-\u0AFF]/g }, // Gujarati
    { code: 'or', regex: /[\u0B00-\u0B7F]/g }, // Odia
    { code: 'ta', regex: /[\u0B80-\u0BFF]/g }, // Tamil
    { code: 'te', regex: /[\u0C00-\u0C7F]/g }, // Telugu
    { code: 'kn', regex: /[\u0C80-\u0CFF]/g }, // Kannada
    { code: 'ml', regex: /[\u0D00-\u0D7F]/g }, // Malayalam
    { code: 'ur', regex: /[\u0600-\u06FF]/g }, // Urdu / Arabic script
  ];

  const latinCount = (text.match(/[A-Za-z]/g) ?? []).length;
  let topRegionalCode: string | null = null;
  let topRegionalCount = 0;

  for (const s of scripts) {
    const count = (text.match(s.regex) ?? []).length;
    if (count > topRegionalCount) {
      topRegionalCount = count;
      topRegionalCode = s.code;
    }
  }

  if (topRegionalCode && topRegionalCount >= 12) {
    return latinCount >= 30 ? `${topRegionalCode}-en` : topRegionalCode;
  }
  return latinCount >= 10 ? 'en' : 'unknown';
}
