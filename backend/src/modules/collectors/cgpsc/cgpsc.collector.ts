import { CollectorType } from '@prisma/client';
import {
  CollectorContext,
  CollectorFetchResult,
  SourceCollectorAdapter,
} from '../base/collector.interface';
import { collectFromOfficialPortal } from '../base/portal-parser.helper';

/**
 * Chhattisgarh Public Service Commission (CGPSC) Official Collector.
 * Covers psc.cg.gov.in Advertisements, State Service Exam (SSE), Civil Judge, Model Answers, Results.
 */
export class CgpscOfficialCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'CGPSC_OFFICIAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: 'CGPSC',
      keywordRegex:
        /(advertisement|advt|state\s*service|sse\b|civil\s*judge|assistant\s*professor|medical|forest|model\s*answer|result|selection\s*list|admit\s*card|corrigendum|amendment|notification|interview|vigyapan)/i,
      referenceRegex: /\b(?:Advt\.?\s*No\.?|No\.?)\s*[0-9]{1,3}\/20\d{2}(?:\/[A-Za-z0-9-]+)?\b/i,
      allowedHostSuffixes: ['psc.cg.gov.in', 'cg.gov.in'],
      defaultStateCodes: ['CG'],
    });
  }
}
