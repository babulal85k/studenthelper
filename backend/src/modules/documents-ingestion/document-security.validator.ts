import { BadRequestException, Injectable } from '@nestjs/common';
import { createHash } from 'crypto';

export const ALLOWED_DOCUMENT_MIME_TYPES = new Set([
  'application/pdf',
  'image/jpeg',
  'image/png',
]);

export const MAX_DOCUMENT_BYTES = 25 * 1024 * 1024; // 25 MB

export interface DocumentSecurityScanResult {
  valid: boolean;
  detectedMimeType: string;
  fileSizeBytes: number;
  sha256Hash: string;
  safetyScanPassed: boolean;
  warnings: string[];
  rejectionReason?: string;
}

const PDF_DANGEROUS_TOKENS = [
  /\/JavaScript\b/i,
  /\/JS\s*(\(|<|\d+\s+\d+\s+R)/i,
  /\/Launch\b/i,
  /\/SubmitForm\b/i,
  /\/ImportData\b/i,
  /\/RichMedia\b/i,
  /\/XFA\b/i,
];

/**
 * Validates downloaded or uploaded official recruitment documents before any parser touches them:
 * - Restricts file types by inspecting actual binary magic bytes (never trusts filename/HTTP header alone).
 * - Enforces maximum 25 MB size limit and non-empty payloads.
 * - Scans PDF structure for dangerous embedded JavaScript/Launch/XFA actions.
 * - Computes immutable SHA-256 content hash for deduplication.
 */
@Injectable()
export class DocumentSecurityValidator {
  validateAndScan(
    buffer: Buffer,
    declaredMimeType?: string,
    maxBytes: number = MAX_DOCUMENT_BYTES,
  ): DocumentSecurityScanResult {
    if (!buffer || buffer.length === 0) {
      return {
        valid: false,
        detectedMimeType: 'application/octet-stream',
        fileSizeBytes: 0,
        sha256Hash: '',
        safetyScanPassed: false,
        warnings: [],
        rejectionReason: 'Document file is empty.',
      };
    }

    if (buffer.length > maxBytes) {
      return {
        valid: false,
        detectedMimeType: declaredMimeType ?? 'application/octet-stream',
        fileSizeBytes: buffer.length,
        sha256Hash: '',
        safetyScanPassed: false,
        warnings: [],
        rejectionReason: `Document exceeds maximum permitted size (${Math.round(maxBytes / (1024 * 1024))} MB).`,
      };
    }

    const detectedMime = this.detectMimeFromMagicBytes(buffer);
    if (!detectedMime || !ALLOWED_DOCUMENT_MIME_TYPES.has(detectedMime)) {
      return {
        valid: false,
        detectedMimeType: detectedMime ?? 'application/octet-stream',
        fileSizeBytes: buffer.length,
        sha256Hash: createHash('sha256').update(buffer).digest('hex'),
        safetyScanPassed: false,
        warnings: [],
        rejectionReason:
          'Unsupported or spoofed file type. Only valid PDF, JPEG, and PNG documents are permitted.',
      };
    }

    const warnings: string[] = [];
    if (
      declaredMimeType &&
      declaredMimeType.split(';')[0].trim().toLowerCase() !== detectedMime
    ) {
      warnings.push(
        `Declared MIME '${declaredMimeType}' differed from binary signature '${detectedMime}'.`,
      );
    }

    const sha256Hash = createHash('sha256').update(buffer).digest('hex');

    if (detectedMime === 'application/pdf') {
      const scanError = this.scanPdfForMaliciousConstructs(buffer);
      if (scanError) {
        return {
          valid: false,
          detectedMimeType: detectedMime,
          fileSizeBytes: buffer.length,
          sha256Hash,
          safetyScanPassed: false,
          warnings,
          rejectionReason: scanError,
        };
      }
    }

    return {
      valid: true,
      detectedMimeType: detectedMime,
      fileSizeBytes: buffer.length,
      sha256Hash,
      safetyScanPassed: true,
      warnings,
    };
  }

  assertSafeOrThrow(buffer: Buffer, declaredMimeType?: string): DocumentSecurityScanResult {
    const res = this.validateAndScan(buffer, declaredMimeType);
    if (!res.valid || !res.safetyScanPassed) {
      throw new BadRequestException(res.rejectionReason ?? 'Document failed security validation.');
    }
    return res;
  }

  private detectMimeFromMagicBytes(buffer: Buffer): string | null {
    // PDF: %PDF- (allow up to 16 leading whitespace/BOM bytes)
    const headAscii = buffer.subarray(0, Math.min(32, buffer.length)).toString('latin1');
    if (headAscii.includes('%PDF-')) {
      return 'application/pdf';
    }
    // JPEG: FF D8 FF
    if (buffer.length >= 3 && buffer[0] === 0xff && buffer[1] === 0xd8 && buffer[2] === 0xff) {
      return 'image/jpeg';
    }
    // PNG: 89 50 4E 47 0D 0A 1A 0A
    if (
      buffer.length >= 8 &&
      buffer[0] === 0x89 &&
      buffer[1] === 0x50 &&
      buffer[2] === 0x4e &&
      buffer[3] === 0x47 &&
      buffer[4] === 0x0d &&
      buffer[5] === 0x0a &&
      buffer[6] === 0x1a &&
      buffer[7] === 0x0a
    ) {
      return 'image/png';
    }
    return null;
  }

  private scanPdfForMaliciousConstructs(buffer: Buffer): string | null {
    // Inspect PDF dictionary tokens in latin1 (preserves raw PDF keywords safely)
    const textView = buffer.toString('latin1');
    for (const pattern of PDF_DANGEROUS_TOKENS) {
      if (pattern.test(textView)) {
        return `PDF rejected by security scanner: disallowed active content token (${pattern.source}).`;
      }
    }
    return null;
  }
}
