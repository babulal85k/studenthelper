import { CollectorType } from '@prisma/client';
import { parseRssOrAtomXml } from '../../sources/sources.module';
import {
  buildCandidateHash,
  classifyNoticeType,
  CollectedNoticeCandidate,
  CollectorContext,
  CollectorFetchResult,
  computeSha256,
  deriveFileNameFromUrl,
  extractAnchorLinks,
  SourceCollectorAdapter,
} from './collector.interface';

const NOTICE_KEYWORDS_REGEX =
  /(recruit|vacanc|notific|advertis|advt|exam|admit|hall\s*ticket|result|answer\s*key|cutoff|cut-off|merit|postpone|corrigendum|syllabus|counselling|selection|interview|apprentice|bharti|pariksha|chayan)/i;

export class GenericRssCollectorAdapter implements SourceCollectorAdapter {
  readonly collectorType = CollectorType.RSS;

  constructor(readonly adapterKey: string = 'RSS_ATOM') {}

  async collect(context: CollectorContext): Promise<CollectorFetchResult> {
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

    const parsed = parseRssOrAtomXml(res.body);
    const candidates: CollectedNoticeCandidate[] = parsed.map((draft) => {
      const isPdf = /\.pdf(\?|$)/i.test(draft.noticeUrl);
      return {
        referenceNumber: draft.referenceNumber,
        title: draft.title,
        noticeUrl: draft.noticeUrl,
        noticeType: classifyNoticeType(draft.title, context.sourceCategory),
        publishedAt: draft.publishedAt,
        stateCodes: draft.stateCodes?.length ? draft.stateCodes : [context.stateCode],
        rawSummary: draft.rawSummary,
        documents: isPdf
          ? [
              {
                url: draft.noticeUrl,
                fileName: deriveFileNameFromUrl(draft.noticeUrl),
                mimeType: 'application/pdf',
                title: draft.title,
              },
            ]
          : [],
        contentHash: buildCandidateHash(
          context.authorityCode,
          draft.referenceNumber,
          draft.title,
          draft.noticeUrl,
        ),
      };
    });

    return {
      notModified: false,
      httpStatusCode: res.status,
      etag: res.etag,
      lastModified: res.lastModified,
      pageContentHash: computeSha256(res.body),
      candidates,
    };
  }
}

export class GenericOfficialApiCollectorAdapter implements SourceCollectorAdapter {
  readonly collectorType = CollectorType.OFFICIAL_API;

  constructor(readonly adapterKey: string = 'OFFICIAL_API') {}

  async collect(context: CollectorContext): Promise<CollectorFetchResult> {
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

    const rawJson = JSON.parse(res.body) as unknown;
    const rows = Array.isArray(rawJson)
      ? rawJson
      : (rawJson as { items?: unknown[]; data?: unknown[] })?.items ??
        (rawJson as { data?: unknown[] })?.data ??
        [];

    const candidates: CollectedNoticeCandidate[] = [];
    for (const row of rows) {
      if (typeof row !== 'object' || row === null) continue;
      const obj = row as Record<string, unknown>;
      const title = String(obj.title ?? obj.headline ?? '').trim();
      const noticeUrl = String(obj.noticeUrl ?? obj.pdfUrl ?? obj.url ?? context.endpointUrl).trim();
      if (!title || !noticeUrl.startsWith('https://')) continue;

      const ref = String(
        obj.referenceNumber ??
          obj.advertisementNumber ??
          obj.id ??
          `${context.authorityCode}-${computeSha256(`${title}|${noticeUrl}`).slice(0, 10).toUpperCase()}`,
      ).trim();

      const pdfUrl = typeof obj.pdfUrl === 'string' && obj.pdfUrl.startsWith('https://')
        ? obj.pdfUrl
        : /\.pdf(\?|$)/i.test(noticeUrl)
          ? noticeUrl
          : null;

      candidates.push({
        referenceNumber: ref,
        title,
        noticeUrl,
        noticeType: classifyNoticeType(title, context.sourceCategory),
        publishedAt: obj.publishedAt ? new Date(String(obj.publishedAt)) : undefined,
        stateCodes: Array.isArray(obj.stateCodes)
          ? obj.stateCodes.map((s) => String(s).toUpperCase())
          : [context.stateCode],
        rawSummary: typeof obj.summary === 'string' ? obj.summary.slice(0, 500) : undefined,
        documents: pdfUrl
          ? [
              {
                url: pdfUrl,
                fileName: deriveFileNameFromUrl(pdfUrl),
                mimeType: 'application/pdf',
                title,
              },
            ]
          : [],
        contentHash: buildCandidateHash(context.authorityCode, ref, title, noticeUrl),
      });
    }

    return {
      notModified: false,
      httpStatusCode: res.status,
      etag: res.etag,
      lastModified: res.lastModified,
      pageContentHash: computeSha256(res.body),
      candidates,
    };
  }
}

export class GenericPortalMonitorCollectorAdapter implements SourceCollectorAdapter {
  constructor(
    readonly adapterKey: string = 'AUTHORIZED_WEBSITE_MONITOR',
    readonly collectorType: CollectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    private readonly keywordPattern: RegExp = NOTICE_KEYWORDS_REGEX,
  ) {}

  async collect(context: CollectorContext): Promise<CollectorFetchResult> {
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

    const links = extractAnchorLinks(res.body, context.endpointUrl);
    const relevant = links.filter((link) => link.isPdf || this.keywordPattern.test(link.text));

    const candidates: CollectedNoticeCandidate[] = relevant.slice(0, 60).map((link) => {
      const refHash = computeSha256(`${context.authorityCode}|${link.href}`).slice(0, 10).toUpperCase();
      const referenceNumber = `${context.authorityCode}-${refHash}`;
      return {
        referenceNumber,
        title: link.text,
        noticeUrl: link.href,
        noticeType: classifyNoticeType(link.text, context.sourceCategory),
        stateCodes: [context.stateCode],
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
          referenceNumber,
          link.text,
          link.href,
        ),
      };
    });

    return {
      notModified: false,
      httpStatusCode: res.status,
      etag: res.etag,
      lastModified: res.lastModified,
      pageContentHash: computeSha256(res.body),
      candidates,
    };
  }
}
