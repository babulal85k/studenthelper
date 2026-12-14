import { CollectorType } from '@prisma/client';
import { parseRssOrAtomXml } from '../../sources/sources.module';
import {
  buildCandidateHash,
  classifyNoticeType,
  CollectedNoticeCandidate,
  CollectorContext,
  CollectorFetchResult,
  computeSha256,
  SourceCollectorAdapter,
} from '../base/collector.interface';

const MAX_SUMMARY_CHARS = 260;

/**
 * Approved News & Authorized Regional Publisher RSS Collector.
 * Copyright compliance: stores ONLY headline, short attributed summary (<=260 chars),
 * publisher metadata, and original URL — never reproduces full copyrighted article bodies.
 */
export class ApprovedNewsRssCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'APPROVED_NEWS_RSS';
  readonly collectorType = CollectorType.RSS;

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

    const items = parseRssOrAtomXml(res.body);
    const candidates: CollectedNoticeCandidate[] = items.slice(0, 35).map((item) => {
      const ref = `NEWS-${computeSha256(item.noticeUrl).slice(0, 10).toUpperCase()}`;
      const snippet = (item.rawSummary ?? item.title)
        .replace(/<[^>]+>/g, ' ')
        .replace(/\s+/g, ' ')
        .trim()
        .slice(0, MAX_SUMMARY_CHARS);

      return {
        referenceNumber: ref,
        title: item.title,
        noticeUrl: item.noticeUrl,
        noticeType: classifyNoticeType(item.title, 'NEWS'),
        publishedAt: item.publishedAt,
        stateCodes: [context.stateCode || 'IN'],
        rawSummary: `${snippet} — Source: ${context.authorityName}`,
        documents: [],
        contentHash: buildCandidateHash(context.authorityCode, ref, item.title, item.noticeUrl),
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
