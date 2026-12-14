import { CollectorType } from '@prisma/client';
import {
  CollectorContext,
  CollectorFetchResult,
  SourceCollectorAdapter,
} from '../base/collector.interface';
import { collectFromOfficialPortal } from '../base/portal-parser.helper';

/**
 * Madhya Pradesh Public Service Commission (MPPSC) Official Collector.
 * Covers mppsc.mp.gov.in What's New, State Service / State Forest Service Advts, Corrigenda, Results.
 */
export class MppscOfficialCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'MPPSC_OFFICIAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: 'MPPSC',
      keywordRegex:
        /(advertisement|advt|state\s*service|state\s*forest|assistant\s*professor|engineering|medical|admit\s*card|provisional\s*answer|final\s*answer|result|selection\s*list|corrigendum|vigyapti|exam\s*schedule|interview)/i,
      referenceRegex: /\b(?:Advt\.?\s*No\.?|No\.?)\s*[0-9]{1,3}\/20\d{2}\b/i,
      allowedHostSuffixes: ['mppsc.mp.gov.in', 'mp.gov.in'],
      defaultStateCodes: ['MP'],
    });
  }
}
