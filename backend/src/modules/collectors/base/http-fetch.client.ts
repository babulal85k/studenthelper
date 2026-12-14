import { BadRequestException, Injectable, Logger } from '@nestjs/common';
import {
  AccessPolicyBlockedError,
  CompliantHttpFetcherPort,
  detectAccessBarrier,
  HttpFetchResponse,
} from './collector.interface';

const PRIVATE_OR_LOCAL_HOST_PATTERNS = [
  /^localhost$/i,
  /^127\./,
  /^10\./,
  /^192\.168\./,
  /^169\.254\./,
  /^172\.(1[6-9]|2\d|3[0-1])\./,
  /^\[?::1\]?$/,
  /^0\.0\.0\.0$/,
  /\.local$/i,
  /\.internal$/i,
];

/**
 * Evaluates a robots.txt body for our collector user-agent (or wildcard `*`).
 * Returns false if a matching Disallow rule blocks the target URL path.
 */
export function isPathAllowedByRobotsTxt(
  robotsTxt: string,
  pathname: string,
  userAgent = 'StudentHelper-OfficialSourceCollector',
): boolean {
  const lines = robotsTxt.split(/\r?\n/);
  const uaLower = userAgent.toLowerCase();
  let currentApplies = false;
  const disallowRules: string[] = [];
  const allowRules: string[] = [];

  for (const rawLine of lines) {
    const clean = rawLine.replace(/#.*$/, '').trim();
    if (!clean) continue;
    const colonIdx = clean.indexOf(':');
    if (colonIdx <= 0) continue;
    const directive = clean.slice(0, colonIdx).trim().toLowerCase();
    const value = clean.slice(colonIdx + 1).trim();

    if (directive === 'user-agent') {
      const target = value.toLowerCase();
      currentApplies = target === '*' || uaLower.includes(target);
    } else if (currentApplies && directive === 'disallow' && value) {
      disallowRules.push(value);
    } else if (currentApplies && directive === 'allow' && value) {
      allowRules.push(value);
    }
  }

  let longestAllow = 0;
  for (const rule of allowRules) {
    if (pathname.startsWith(rule) && rule.length > longestAllow) {
      longestAllow = rule.length;
    }
  }

  let longestDisallow = 0;
  for (const rule of disallowRules) {
    if (pathname.startsWith(rule) && rule.length > longestDisallow) {
      longestDisallow = rule.length;
    }
  }

  if (longestDisallow === 0) return true;
  return longestAllow >= longestDisallow;
}

/**
 * Validates that an external collector target uses HTTPS and does not target
 * internal/metadata/loopback network ranges (SSRF protection).
 */
export function assertSafeExternalHttpsUrl(rawUrl: string): URL {
  let parsed: URL;
  try {
    parsed = new URL(rawUrl);
  } catch {
    throw new BadRequestException(`Invalid official source URL: ${rawUrl}`);
  }
  if (parsed.protocol !== 'https:') {
    throw new BadRequestException('Official source endpoints must strictly use HTTPS.');
  }
  const host = parsed.hostname.toLowerCase();
  for (const pattern of PRIVATE_OR_LOCAL_HOST_PATTERNS) {
    if (pattern.test(host)) {
      throw new BadRequestException(`Blocked private or loopback source host: ${host}`);
    }
  }
  return parsed;
}

@Injectable()
export class CompliantHttpFetcher implements CompliantHttpFetcherPort {
  private readonly logger = new Logger(CompliantHttpFetcher.name);

  async fetchText(
    url: string,
    options?: {
      etag?: string | null;
      lastModified?: string | null;
      maxRetries?: number;
      timeoutMs?: number;
      maxBytes?: number;
    },
  ): Promise<HttpFetchResponse> {
    assertSafeExternalHttpsUrl(url);

    const maxRetries = options?.maxRetries ?? 2;
    const timeoutMs = options?.timeoutMs ?? 15_000;
    const maxBytes = options?.maxBytes ?? 5 * 1024 * 1024;

    const headers: Record<string, string> = {
      'User-Agent': 'StudentHelper-OfficialSourceCollector/1.0 (+https://studenthelper.in)',
      Accept: 'application/json, application/rss+xml, application/xml, text/xml, text/html;q=0.9',
    };
    if (options?.etag) {
      headers['If-None-Match'] = options.etag;
    }
    if (options?.lastModified) {
      headers['If-Modified-Since'] = options.lastModified;
    }

    let lastError: unknown;
    for (let attempt = 0; attempt <= maxRetries; attempt++) {
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), timeoutMs);

      try {
        const response = await fetch(url, {
          method: 'GET',
          headers,
          redirect: 'follow',
          signal: controller.signal,
        });
        clearTimeout(timer);

        // Re-validate final URL after redirects to block SSRF open-redirect hops
        if (response.url) {
          assertSafeExternalHttpsUrl(response.url);
        }

        // Conditional GET: source unchanged — avoid unnecessary re-download
        if (response.status === 304) {
          return {
            status: 304,
            notModified: true,
            body: '',
            contentType: response.headers.get('content-type') ?? '',
            etag: response.headers.get('etag') ?? options?.etag ?? null,
            lastModified: response.headers.get('last-modified') ?? options?.lastModified ?? null,
          };
        }

        const contentLength = Number(response.headers.get('content-length') ?? 0);
        if (contentLength > maxBytes) {
          throw new BadRequestException(
            `Source response exceeds maximum allowed size (${maxBytes} bytes).`,
          );
        }

        const body = await response.text();
        if (Buffer.byteLength(body, 'utf8') > maxBytes) {
          throw new BadRequestException(
            `Source response body exceeds maximum allowed size (${maxBytes} bytes).`,
          );
        }

        const barrier = detectAccessBarrier(response.status, body);
        if (barrier) {
          throw new AccessPolicyBlockedError(
            `Access restricted at official source (${barrier}). Automatic bypass is disabled by policy.`,
            response.status,
            barrier,
          );
        }

        if (!response.ok) {
          // Retry only on transient 5xx responses
          if (response.status >= 500 && attempt < maxRetries) {
            await this.backoffDelay(attempt, response.headers.get('retry-after'));
            continue;
          }
          throw new Error(`HTTP ${response.status} from ${url}`);
        }

        return {
          status: response.status,
          notModified: false,
          body,
          contentType: response.headers.get('content-type') ?? '',
          etag: response.headers.get('etag'),
          lastModified: response.headers.get('last-modified'),
        };
      } catch (err) {
        clearTimeout(timer);
        if (err instanceof AccessPolicyBlockedError || err instanceof BadRequestException) {
          throw err;
        }
        lastError = err;
        if (attempt < maxRetries) {
          this.logger.warn(
            `Collector HTTP retry ${attempt + 1}/${maxRetries} for ${url}: ${
              err instanceof Error ? err.message : 'network error'
            }`,
          );
          await this.backoffDelay(attempt, null);
        }
      }
    }

    throw lastError instanceof Error ? lastError : new Error(`Failed to fetch ${url}`);
  }

  private async backoffDelay(attempt: number, retryAfterHeader: string | null): Promise<void> {
    const retryAfterSec = retryAfterHeader ? Number(retryAfterHeader) : NaN;
    const delayMs = Number.isFinite(retryAfterSec) && retryAfterSec > 0
      ? Math.min(retryAfterSec * 1000, 10_000)
      : Math.min(500 * Math.pow(2, attempt), 8_000);
    await new Promise((resolve) => setTimeout(resolve, delayMs));
  }
}
