import { CollectorType } from '@prisma/client';
import { createHash } from 'crypto';

export type DiscoveredNoticeType =
  | 'RECRUITMENT'
  | 'RESULT'
  | 'ADMIT_CARD'
  | 'ANSWER_KEY'
  | 'EXAM_SCHEDULE'
  | 'CORRECTION'
  | 'POSTPONEMENT'
  | 'NEWS';

export interface CollectedDocumentRef {
  url: string;
  fileName: string;
  mimeType: string;
  title?: string;
}

export interface CollectedNoticeCandidate {
  referenceNumber: string;
  title: string;
  noticeUrl: string;
  noticeType: DiscoveredNoticeType;
  publishedAt?: Date;
  stateCodes: string[];
  rawSummary?: string;
  documents: CollectedDocumentRef[];
  contentHash: string;
}

export interface CollectorFetchResult {
  notModified: boolean;
  httpStatusCode: number;
  etag?: string | null;
  lastModified?: string | null;
  pageContentHash: string;
  candidates: CollectedNoticeCandidate[];
}

export interface HttpFetchResponse {
  status: number;
  notModified: boolean;
  body: string;
  contentType: string;
  etag: string | null;
  lastModified: string | null;
}

export interface CompliantHttpFetcherPort {
  fetchText(
    url: string,
    options?: {
      etag?: string | null;
      lastModified?: string | null;
      maxRetries?: number;
      timeoutMs?: number;
      maxBytes?: number;
    },
  ): Promise<HttpFetchResponse>;
}

export interface CollectorContext {
  sourceId: string;
  authorityCode: string;
  authorityName: string;
  stateCode: string;
  sourceCategory: string;
  endpointUrl: string;
  accessPolicy: string;
  etag?: string | null;
  lastModifiedHeader?: string | null;
  configJson?: Record<string, unknown> | null;
  fetcher: CompliantHttpFetcherPort;
}

export interface SourceCollectorAdapter {
  readonly adapterKey: string;
  readonly collectorType: CollectorType;
  collect(context: CollectorContext): Promise<CollectorFetchResult>;
}

export class AccessPolicyBlockedError extends Error {
  constructor(
    message: string,
    public readonly httpStatusCode?: number,
    public readonly reason: string = 'ACCESS_BARRIER',
  ) {
    super(message);
    this.name = 'AccessPolicyBlockedError';
  }
}

export function computeSha256(input: string | Buffer): string {
  return createHash('sha256').update(input).digest('hex');
}

/**
 * Detects CAPTCHA challenges, anti-bot walls, or authentication gates.
 * StudentHelper strictly refuses to bypass any access control or CAPTCHA.
 */
export function detectAccessBarrier(statusCode: number, body: string): string | null {
  if (statusCode === 401 || statusCode === 403) {
    return `HTTP_${statusCode}_ACCESS_RESTRICTED`;
  }
  if (statusCode === 429) {
    return 'HTTP_429_RATE_LIMITED';
  }
  const sample = body.slice(0, 12_000).toLowerCase();
  const captchaMarkers = [
    'g-recaptcha',
    'h-captcha',
    'cf-turnstile',
    'just a moment...',
    'checking your browser before accessing',
    'verify you are human',
    'captcha-container',
    'enter the captcha',
  ];
  for (const marker of captchaMarkers) {
    if (sample.includes(marker)) {
      return `CAPTCHA_OR_BOT_PROTECTION_DETECTED (${marker})`;
    }
  }
  return null;
}

/**
 * Classifies an official notice headline into a StudentHelper content module type.
 */
export function classifyNoticeType(title: string, fallbackCategory?: string): DiscoveredNoticeType {
  const lower = title.toLowerCase();
  if (/(admit\s*card|hall\s*ticket|call\s*letter|e-admit)/i.test(lower)) return 'ADMIT_CARD';
  if (/(answer\s*key|model\s*answer|provisional\s*key|objection\s*link)/i.test(lower)) return 'ANSWER_KEY';
  if (/(final\s*result|merit\s*list|cut\s*off|cutoff|selection\s*list|result\s*declared|score\s*card|\bresult\b)/i.test(lower)) {
    return 'RESULT';
  }
  if (/(postpone|reschedule|deferred|cancelled|cancellation)/i.test(lower)) return 'POSTPONEMENT';
  if (/(corrigendum|addendum|amendment|extension|extended|last\s*date|revised\s*notice)/i.test(lower)) {
    return 'CORRECTION';
  }
  if (/(exam\s*schedule|exam\s*date|time\s*table|calendar|examination\s*date)/i.test(lower)) {
    return 'EXAM_SCHEDULE';
  }
  if (fallbackCategory?.toUpperCase() === 'NEWS') return 'NEWS';
  return 'RECRUITMENT';
}

/**
 * Extracts permitted public anchor links and PDF document links from official HTML pages.
 */
export function extractAnchorLinks(
  html: string,
  baseUrl: string,
): Array<{ href: string; text: string; isPdf: boolean }> {
  const results: Array<{ href: string; text: string; isPdf: boolean }> = [];
  const seen = new Set<string>();
  const anchorRegex = /<a\b[^>]*href=["']([^"'#]+)["'][^>]*>([\s\S]*?)<\/a>/gi;
  let match: RegExpExecArray | null;

  while ((match = anchorRegex.exec(html)) !== null) {
    const rawHref = match[1].trim();
    const rawText = match[2]
      .replace(/<[^>]+>/g, ' ')
      .replace(/\s+/g, ' ')
      .replace(/&amp;/g, '&')
      .replace(/&nbsp;/g, ' ')
      .trim();

    if (!rawHref || rawText.length < 6) continue;
    if (/^(javascript:|mailto:|tel:)/i.test(rawHref)) continue;

    let resolved: URL;
    try {
      resolved = new URL(rawHref, baseUrl);
    } catch {
      continue;
    }
    if (resolved.protocol !== 'https:') continue;

    const fullUrl = resolved.toString();
    if (seen.has(fullUrl)) continue;
    seen.add(fullUrl);

    const isPdf = /\.pdf(\?|$)/i.test(resolved.pathname + resolved.search);
    results.push({ href: fullUrl, text: rawText.slice(0, 280), isPdf });
  }

  return results;
}

export function deriveFileNameFromUrl(url: string, fallback = 'official_notice.pdf'): string {
  try {
    const pathname = new URL(url).pathname;
    const base = pathname.split('/').filter(Boolean).pop();
    if (base && base.length >= 3) {
      return decodeURIComponent(base).replace(/[^a-zA-Z0-9._-]/g, '_').slice(0, 140);
    }
  } catch {
    // use fallback
  }
  return fallback;
}

export function buildCandidateHash(
  authorityCode: string,
  referenceNumber: string,
  title: string,
  noticeUrl: string,
): string {
  const normalizedTitle = title.trim().toLowerCase().replace(/\s+/g, ' ');
  return computeSha256(
    `${authorityCode.toUpperCase()}|${referenceNumber.toUpperCase()}|${normalizedTitle}|${noticeUrl.trim()}`,
  );
}
