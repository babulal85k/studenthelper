import { BadRequestException, Injectable, Logger } from '@nestjs/common';
import { execFile } from 'child_process';
import * as fs from 'fs';
import { promisify } from 'util';
import { detectDocumentLanguage } from '../documents-ingestion/pdf-extractor.service';

const execFileAsync = promisify(execFile);

export interface OcrExtractionOutput {
  provider: string;
  text: string;
  detectedLanguage: string;
  confidence: number;
}

/**
 * Conditional server-side OCR provider invoked ONLY when a SourceDocument is flagged NEEDS_OCR.
 * Supports:
 * - OCR_PROVIDER=google_vision (Google Cloud Vision REST API, requires GOOGLE_VISION_API_KEY)
 * - OCR_PROVIDER=tesseract_cli (Local Tesseract binary with eng+hin language packs)
 * Never fabricates OCR output when no provider is configured.
 */
@Injectable()
export class ConditionalOcrService {
  private readonly logger = new Logger(ConditionalOcrService.name);

  getConfiguredProvider(): string {
    const raw = (process.env.OCR_PROVIDER ?? '').trim().toLowerCase();
    if (raw === 'google_vision' && process.env.GOOGLE_VISION_API_KEY) return 'google_vision';
    if (raw === 'tesseract_cli') return 'tesseract_cli';
    if (process.env.GOOGLE_VISION_API_KEY) return 'google_vision';
    return 'unconfigured';
  }

  async runOcrOnFile(
    filePath: string,
    mimeType: string,
    languageHints: string[] = ['en', 'hi'],
  ): Promise<OcrExtractionOutput> {
    if (!fs.existsSync(filePath)) {
      throw new BadRequestException(`Document file not found for OCR: ${filePath}`);
    }

    const provider = this.getConfiguredProvider();
    if (provider === 'google_vision') {
      return this.runGoogleVisionOcr(filePath, mimeType, languageHints);
    }
    if (provider === 'tesseract_cli') {
      return this.runTesseractCliOcr(filePath, languageHints);
    }

    throw new BadRequestException(
      'OCR_PROVIDER_NOT_CONFIGURED: Configure GOOGLE_VISION_API_KEY or OCR_PROVIDER=tesseract_cli to OCR scanned official documents.',
    );
  }

  private async runGoogleVisionOcr(
    filePath: string,
    mimeType: string,
    languageHints: string[],
  ): Promise<OcrExtractionOutput> {
    const apiKey = process.env.GOOGLE_VISION_API_KEY!;
    const contentBase64 = fs.readFileSync(filePath).toString('base64');

    const isPdf = mimeType === 'application/pdf';
    const endpoint = isPdf
      ? `https://vision.googleapis.com/v1/files:annotate?key=${encodeURIComponent(apiKey)}`
      : `https://vision.googleapis.com/v1/images:annotate?key=${encodeURIComponent(apiKey)}`;

    const body = isPdf
      ? {
          requests: [
            {
              inputConfig: { content: contentBase64, mimeType: 'application/pdf' },
              features: [{ type: 'DOCUMENT_TEXT_DETECTION' }],
              imageContext: { languageHints },
              pages: [1, 2, 3, 4, 5],
            },
          ],
        }
      : {
          requests: [
            {
              image: { content: contentBase64 },
              features: [{ type: 'DOCUMENT_TEXT_DETECTION' }],
              imageContext: { languageHints },
            },
          ],
        };

    const res = await fetch(endpoint, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });

    if (!res.ok) {
      const errText = await res.text();
      this.logger.warn(`Google Vision OCR failed (${res.status}): ${errText.slice(0, 200)}`);
      throw new BadRequestException(`Google Vision OCR failed with HTTP ${res.status}`);
    }

    const json = (await res.json()) as {
      responses?: Array<{
        fullTextAnnotation?: { text?: string };
        responses?: Array<{ fullTextAnnotation?: { text?: string } }>;
      }>;
    };

    const pagesText: string[] = [];
    const first = json.responses?.[0];
    if (isPdf && first?.responses) {
      first.responses.forEach((p, idx) => {
        const t = p.fullTextAnnotation?.text?.trim();
        if (t) pagesText.push(`--- PAGE ${idx + 1} ---\n${t}`);
      });
    } else if (first?.fullTextAnnotation?.text) {
      pagesText.push(`--- PAGE 1 ---\n${first.fullTextAnnotation.text.trim()}`);
    }

    const combined = pagesText.join('\n\n').trim();
    return {
      provider: 'google_vision',
      text: combined,
      detectedLanguage: detectDocumentLanguage(combined),
      confidence: combined.length > 30 ? 0.88 : 0.35,
    };
  }

  private async runTesseractCliOcr(
    filePath: string,
    languageHints: string[],
  ): Promise<OcrExtractionOutput> {
    const langFlag = languageHints.includes('hi') ? 'eng+hin' : 'eng';
    const { stdout } = await execFileAsync('tesseract', [filePath, 'stdout', '-l', langFlag], {
      timeout: 30_000,
      maxBuffer: 10 * 1024 * 1024,
    });
    const text = stdout.trim();
    return {
      provider: 'tesseract_cli',
      text: text ? `--- PAGE 1 ---\n${text}` : '',
      detectedLanguage: detectDocumentLanguage(text),
      confidence: text.length > 30 ? 0.78 : 0.3,
    };
  }
}
