import {
  buildCandidateHash,
  classifyNoticeType,
  CollectedNoticeCandidate,
  CollectorContext,
  CollectorFetchResult,
  computeSha256,
  deriveFileNameFromUrl,
  extractAnchorLinks,
} from './collector.interface';

export interface PortalExtractionProfile {
  authorityPrefix: string;
  keywordRegex: RegExp;
  referenceRegex?: RegExp;
  allowedHostSuffixes?: string[];
  maxItems?: number;
  defaultStateCodes?: string[];
}

/**
 * Shared compliant HTML/JSON portal extractor tuned per official authority profile.
 * Extracts only permitted public notice links & PDF references without scraping private content.
 */
export async function collectFromOfficialPortal(
  context: CollectorContext,
  profile: PortalExtractionProfile,
): Promise<CollectorFetchResult> {
  const res = await context.fetcher.fetchText(context.endpointUrl, {
    etag: context.etag,
    lastModified: context.lastModifiedHeader,
  });

  if (res.notModified) {
    return {
      notModified: true,
      httpStatusCode: res.status,
      etag: res.etag,
      lastModified: res.lastModified,
      pageContentHash: '',
      candidates: [],
    };
  }

  const trimmed = res.body.trim();
  const candidates: CollectedNoticeCandidate[] = [];

  if (trimmed.startsWith('{') || trimmed.startsWith('[')) {
    candidates.push(...extractFromJsonPayload(trimmed, context, profile));
  } else {
    candidates.push(...extractFromHtmlPayload(res.body, context, profile));
  }

  return {
    notModified: false,
    httpStatusCode: res.status,
    etag: res.etag,
    lastModified: res.lastModified,
    pageContentHash: computeSha256(res.body),
    candidates: candidates.slice(0, profile.maxItems ?? 50),
  };
}

function extractFromHtmlPayload(
  html: string,
  context: CollectorContext,
  profile: PortalExtractionProfile,
): CollectedNoticeCandidate[] {
  const anchors = extractAnchorLinks(html, context.endpointUrl);
  const candidates: CollectedNoticeCandidate[] = [];
  const seenRefs = new Set<string>();

  for (const link of anchors) {
    if (profile.allowedHostSuffixes?.length) {
      const host = new URL(link.href).hostname.toLowerCase();
      const allowed = profile.allowedHostSuffixes.some(
        (suffix) => host === suffix || host.endsWith(`.${suffix}`),
      );
      if (!allowed) continue;
    }

    if (!link.isPdf && !profile.keywordRegex.test(link.text)) {
      continue;
    }

    const extractedRef = extractOfficialRef(link.text, link.href, profile);
    if (seenRefs.has(extractedRef)) continue;
    seenRefs.add(extractedRef);

    const stateCodes = profile.defaultStateCodes?.length
      ? profile.defaultStateCodes
      : [context.stateCode];

    candidates.push({
      referenceNumber: extractedRef,
      title: link.text,
      noticeUrl: link.href,
      noticeType: classifyNoticeType(link.text, context.sourceCategory),
      publishedAt: extractDateFromText(link.text),
      stateCodes,
      documents: link.isPdf
        ? [
            {
              url: link.href,
              fileName: deriveFileNameFromUrl(link.href),
              mimeType: 'application/pdf',
              title: link.text,
            },
          ]
        : [],
      contentHash: buildCandidateHash(
        context.authorityCode,
        extractedRef,
        link.text,
        link.href,
      ),
    });
  }

  return candidates;
}

function extractFromJsonPayload(
  rawJson: string,
  context: CollectorContext,
  profile: PortalExtractionProfile,
): CollectedNoticeCandidate[] {
  let parsed: unknown;
  try {
    parsed = JSON.parse(rawJson);
  } catch {
    return [];
  }

  const rows: unknown[] = Array.isArray(parsed)
    ? parsed
    : (parsed as { data?: unknown[]; items?: unknown[]; notices?: unknown[] })?.data ??
      (parsed as { items?: unknown[] })?.items ??
      (parsed as { notices?: unknown[] })?.notices ??
      [];

  const candidates: CollectedNoticeCandidate[] = [];
  for (const row of rows) {
    if (typeof row !== 'object' || row === null) continue;
    const obj = row as Record<string, unknown>;
    const title = String(obj.title ?? obj.headline ?? obj.noticeTitle ?? obj.subject ?? '').trim();
    const rawLink = String(
      obj.pdfUrl ?? obj.noticeUrl ?? obj.attachmentUrl ?? obj.url ?? context.endpointUrl,
    ).trim();
    if (!title) continue;

    let resolvedUrl: string;
    try {
      const u = new URL(rawLink, context.endpointUrl);
      if (u.protocol !== 'https:') continue;
      resolvedUrl = u.toString();
    } catch {
      continue;
    }

    const extractedRef =
      String(obj.referenceNumber ?? obj.advertisementNumber ?? obj.cenNo ?? '').trim() ||
      extractOfficialRef(title, resolvedUrl, profile);
    const isPdf = /\.pdf(\?|$)/i.test(resolvedUrl);

    candidates.push({
      referenceNumber: extractedRef,
      title: title.slice(0, 280),
      noticeUrl: resolvedUrl,
      noticeType: classifyNoticeType(title, context.sourceCategory),
      publishedAt: obj.publishedAt
        ? new Date(String(obj.publishedAt))
        : extractDateFromText(title),
      stateCodes: profile.defaultStateCodes?.length
        ? profile.defaultStateCodes
        : [context.stateCode],
      documents: isPdf
        ? [
            {
              url: resolvedUrl,
              fileName: deriveFileNameFromUrl(resolvedUrl),
              mimeType: 'application/pdf',
              title: title.slice(0, 280),
            },
          ]
        : [],
      contentHash: buildCandidateHash(
        context.authorityCode,
        extractedRef,
        title,
        resolvedUrl,
      ),
    });
  }

  return candidates;
}

export function extractOfficialRef(
  title: string,
  url: string,
  profile: PortalExtractionProfile,
): string {
  if (profile.referenceRegex) {
    const m = profile.referenceRegex.exec(title) ?? profile.referenceRegex.exec(url);
    if (m && m[0]) {
      const cleaned = m[0].replace(/\s+/g, '-').replace(/[^A-Za-z0-9./_-]/g, '').toUpperCase();
      if (cleaned.length >= 4) {
        return `${profile.authorityPrefix}-${cleaned}`.slice(0, 80);
      }
    }
  }
  const hash = computeSha256(`${profile.authorityPrefix}|${url}`).slice(0, 10).toUpperCase();
  return `${profile.authorityPrefix}-${hash}`;
}

export function extractDateFromText(text: string): Date | undefined {
  // Matches DD-MM-YYYY or DD/MM/YYYY or DD.MM.YYYY commonly used in Indian Govt notices
  const m = /\b(0?[1-9]|[12]\d|3[01])[-/.](0?[1-9]|1[0-2])[-/.](20\d{2})\b/.exec(text);
  if (!m) return undefined;
  const day = Number(m[1]);
  const month = Number(m[2]) - 1;
  const year = Number(m[3]);
  const dt = new Date(Date.UTC(year, month, day));
  return Number.isNaN(dt.getTime()) ? undefined : dt;
}
