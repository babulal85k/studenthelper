import { CollectorType } from '@prisma/client';
import {
  CollectorContext,
  CollectorFetchResult,
  SourceCollectorAdapter,
} from '../base/collector.interface';
import { collectFromOfficialPortal } from '../base/portal-parser.helper';

/**
 * Staff Selection Commission (SSC) Official Portal Collector.
 * Supports ssc.gov.in public notice board HTML and permitted JSON notice endpoints.
 */
export class SscOfficialCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'SSC_OFFICIAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: 'SSC',
      keywordRegex:
        /(cgl|chsl|mts|gd\s*constable|cpo|je\b|steno|selection\s*post|notice|examination|admit|result|answer\s*key|corrigendum|vacancy|recruitment)/i,
      referenceRegex: /\b(?:F\.?\s*No\.?|HQ-?[A-Z0-9-]+|CGL|CHSL|MTS|GD|CPO|JE|PHASE[- ]?[IVX0-9]+)[- /]?[0-9]{2,4}(?:\/[0-9]{2,4})?\b/i,
      allowedHostSuffixes: ['ssc.gov.in', 'ssc.nic.in'],
      defaultStateCodes: ['IN'],
    });
  }
}
