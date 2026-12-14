import { CollectorType } from '@prisma/client';
import {
  CollectorContext,
  CollectorFetchResult,
  SourceCollectorAdapter,
} from '../base/collector.interface';
import { collectFromOfficialPortal } from '../base/portal-parser.helper';

/**
 * Union Public Service Commission (UPSC) Official Portal Collector.
 * Covers upsc.gov.in What's New, Active Examinations, NDA/CDS/CSE/CAPF/IES/CMS notices.
 */
export class UpscOfficialCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'UPSC_OFFICIAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: 'UPSC',
      keywordRegex:
        /(civil\s*services|cse\b|nda\b|cds\b|capf|ies\b|iss\b|cms\b|epfo|ifs\b|examination|advertisement|advt|e-admit|result|interview|answer\s*key|final\s*result|recruitment)/i,
      referenceRegex: /\b(?:Advt\.?\s*No\.?|Exam\.?\s*Notice\s*No\.?)\s*[0-9]{1,2}\/20\d{2}(?:-[A-Z]+)?\b/i,
      allowedHostSuffixes: ['upsc.gov.in', 'upsconline.nic.in'],
      defaultStateCodes: ['IN'],
    });
  }
}
