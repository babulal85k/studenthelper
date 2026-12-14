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

const EDUCATION_AND_JOBS_FILTER =
  /(recruit|vacanc|employment|exam|upsc|ssc|railway|rrb|scholarship|education|university|ugc|aicte|skill|apprentice|youth|scheme|yojana|cabinet|defence|agniveer|police|teacher|digital\s*india|budget|civil\s*services)/i;

/**
 * Press Information Bureau (PIB) Official Government Press Releases Collector.
 * Consumes official pib.gov.in RSS feeds with full source attribution and short summaries.
 */
export class PibOfficialRssCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'PIB_RSS';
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
    const relevant = items.filter(
      (item) =>
        EDUCATION_AND_JOBS_FILTER.test(item.title) ||
        EDUCATION_AND_JOBS_FILTER.test(item.rawSummary ?? ''),
    );

    const candidates: CollectedNoticeCandidate[] = (relevant.length > 0 ? relevant : items.slice(0, 20))
      .slice(0, 40)
      .map((item) => {
        const ref = `PIB-${computeSha256(item.noticeUrl).slice(0, 10).toUpperCase()}`;
        const noticeType = classifyNoticeType(item.title, 'NEWS');
        return {
          referenceNumber: ref,
          title: item.title,
          noticeUrl: item.noticeUrl,
          noticeType,
          publishedAt: item.publishedAt,
          stateCodes: [context.stateCode || 'IN'],
          rawSummary: `Official PIB release: ${item.title.slice(0, 220)}. Read full release on pib.gov.in.`,
          documents: [],
          contentHash: buildCandidateHash('PIB', ref, item.title, item.noticeUrl),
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
