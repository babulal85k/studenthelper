import { DocumentSecurityValidator } from '../src/modules/documents-ingestion/document-security.validator';
import {
  detectDocumentLanguage,
  PdfExtractorService,
} from '../src/modules/documents-ingestion/pdf-extractor.service';

/**
 * Generates a valid minimal multi-page PDF buffer in memory for deterministic testing
 * without relying on external binary files.
 */
function buildTestPdfBuffer(pagesLines: Array<Array<{ text: string; x: number; y: number }>>): Buffer {
  const objects: string[] = [];
  const pageIds: number[] = [];

  // Object 1: Catalog, Object 2: Pages, Object 3: Font Helvetica
  objects.push('1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n');
  objects.push('PLACEHOLDER_PAGES');
  objects.push(
    '3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n',
  );

  let nextId = 4;
  for (const lines of pagesLines) {
    const contentId = nextId++;
    const pageId = nextId++;
    pageIds.push(pageId);

    const commands = lines
      .map((l) => {
        const escaped = l.text.replace(/\\/g, '\\\\').replace(/\(/g, '\\(').replace(/\)/g, '\\)');
        return `BT /F1 11 Tf 1 0 0 1 ${l.x} ${l.y} Tm (${escaped}) Tj ET`;
      })
      .join('\n');

    objects.push(
      `${contentId} 0 obj\n<< /Length ${Buffer.byteLength(commands, 'latin1')} >>\nstream\n${commands}\nendstream\nendobj\n`,
    );
    objects.push(
      `${pageId} 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R >> >> /Contents ${contentId} 0 R >>\nendobj\n`,
    );
  }

  objects[1] = `2 0 obj\n<< /Type /Pages /Kids [${pageIds.map((id) => `${id} 0 R`).join(' ')}] /Count ${pageIds.length} >>\nendobj\n`;

  let pdf = '%PDF-1.4\n';
  const offsets: number[] = [0];
  for (const obj of objects) {
    offsets.push(Buffer.byteLength(pdf, 'latin1'));
    pdf += obj;
  }
  const xrefOffset = Buffer.byteLength(pdf, 'latin1');
  pdf += `xref\n0 ${offsets.length}\n`;
  pdf += '0000000000 65535 f \n';
  for (let i = 1; i < offsets.length; i++) {
    pdf += `${String(offsets[i]).padStart(10, '0')} 00000 n \n`;
  }
  pdf += `trailer\n<< /Size ${offsets.length} /Root 1 0 R >>\nstartxref\n${xrefOffset}\n%%EOF`;
  return Buffer.from(pdf, 'latin1');
}

describe('Document Security Validator & PDF Extraction Engine (Milestone 5)', () => {
  const validator = new DocumentSecurityValidator();
  const extractor = new PdfExtractorService();

  it('rejects spoofed files pretending to be PDFs (magic-byte check)', () => {
    const fakeHtml = Buffer.from('<html><body>Not a PDF</body></html>', 'utf8');
    const res = validator.validateAndScan(fakeHtml, 'application/pdf');
    expect(res.valid).toBe(false);
    expect(res.safetyScanPassed).toBe(false);
    expect(res.rejectionReason).toContain('Unsupported or spoofed');
  });

  it('rejects documents exceeding max file size limit', () => {
    const tinyLimit = 64;
    const pdf = buildTestPdfBuffer([[{ text: 'Test Notice', x: 50, y: 760 }]]);
    const res = validator.validateAndScan(pdf, 'application/pdf', tinyLimit);
    expect(res.valid).toBe(false);
    expect(res.rejectionReason).toContain('maximum permitted size');
  });

  it('blocks PDFs containing active /JavaScript or /Launch threat tokens', () => {
    const maliciousPdf = Buffer.from(
      '%PDF-1.4\n1 0 obj << /OpenAction << /S /JavaScript /JS (app.alert(1)) >> >> endobj\n%%EOF',
      'latin1',
    );
    const res = validator.validateAndScan(maliciousPdf, 'application/pdf');
    expect(res.valid).toBe(false);
    expect(res.safetyScanPassed).toBe(false);
    expect(res.rejectionReason).toContain('security scanner');
  });

  it('extracts multi-page PDF text, page numbers, and tabular vacancy rows cleanly', async () => {
    const pdf = buildTestPdfBuffer([
      [
        { text: 'CGPSC Advertisement No. 08/2026 - State Service Examination', x: 50, y: 780 },
        { text: 'Total Vacancies: 242 | Application Deadline: 30-12-2026', x: 50, y: 750 },
        { text: 'Category', x: 50, y: 700 },
        { text: 'Vacancies', x: 240, y: 700 },
        { text: 'Age Relaxation', x: 400, y: 700 },
        { text: 'General (UR)', x: 50, y: 680 },
        { text: '104', x: 240, y: 680 },
        { text: '0 Years', x: 400, y: 680 },
        { text: 'SC / ST', x: 50, y: 660 },
        { text: '88', x: 240, y: 660 },
        { text: '5 Years', x: 400, y: 660 },
      ],
      [
        { text: 'Photo Requirement: 200x230 px JPEG under 50 KB white background', x: 50, y: 760 },
        { text: 'Signature Requirement: 140x60 px black ink on white paper', x: 50, y: 730 },
      ],
    ]);

    const scan = validator.validateAndScan(pdf, 'application/pdf');
    expect(scan.valid).toBe(true);
    expect(scan.safetyScanPassed).toBe(true);

    const extracted = await extractor.extractFromBuffer(pdf);
    expect(extracted.pageCount).toBe(2);
    expect(extracted.needsOcr).toBe(false);
    expect(extracted.detectedLanguage).toBe('en');
    expect(extracted.pages[0].pageNumber).toBe(1);
    expect(extracted.pages[0].text).toContain('Total Vacancies: 242');
    expect(extracted.pages[1].pageNumber).toBe(2);
    expect(extracted.pages[1].text).toContain('200x230 px');
    expect(extracted.tables.length).toBeGreaterThanOrEqual(1);
    expect(extracted.tables[0].rows.length).toBeGreaterThanOrEqual(3);
  });

  it('flags scanned / image-only PDFs with empty text layer as needsOcr=true', async () => {
    const scannedPdf = buildTestPdfBuffer([[]]);
    const extracted = await extractor.extractFromBuffer(scannedPdf);
    expect(extracted.pageCount).toBe(1);
    expect(extracted.needsOcr).toBe(true);
    expect(extracted.avgCharsPerPage).toBe(0);
  });

  it('detects Hindi (Devanagari), bilingual Hindi-English, and regional Indian scripts', () => {
    expect(detectDocumentLanguage('छत्तीसगढ़ लोक सेवा आयोग भर्ती विज्ञापन परीक्षा तिथि')).toBe('hi');
    expect(
      detectDocumentLanguage(
        'छत्तीसगढ़ लोक सेवा आयोग State Service Examination Recruitment Notification 2026',
      ),
    ).toBe('hi-en');
    expect(detectDocumentLanguage('தமிழ்நாடு அரசு பணியாளர் தேர்வாணையம் அறிவிப்பு')).toBe('ta');
  });
});
