import { CollectorType } from '@prisma/client';
import {
  CollectorContext,
  CollectorFetchResult,
  SourceCollectorAdapter,
} from '../base/collector.interface';
import { collectFromOfficialPortal } from '../base/portal-parser.helper';

/**
 * All-India State Teaching & Education Recruitment Collector.
 * Covers State TETs, PRT/TGT/PGT/Lecturer/Assistant Teacher recruitment, counselling schedules,
 * merit lists, and school education department portals across all Indian States & UTs.
 */
export class StateTeachingPortalCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'STATE_TEACHING_PORTAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: context.authorityCode || 'STATE_TEACHING',
      keywordRegex:
        /(teacher|shikshak|lecturer|vyakhyata|\btet\b|ctet|prt\b|tgt\b|pgt\b|primary\s*teacher|guest\s*teacher|counselling|counseling|document\s*verification|allotment|merit\s*list|admit\s*card|answer\s*key|result|recruitment|vacancy|notification)/i,
      referenceRegex: /\b(?:Advt\.?\s*No\.?|TET|EDU|No\.?)\s*[A-Z0-9-]{1,12}\/20\d{2}\b/i,
      allowedHostSuffixes: ['gov.in', 'nic.in'],
      defaultStateCodes: [context.stateCode || 'IN'],
    });
  }
}
