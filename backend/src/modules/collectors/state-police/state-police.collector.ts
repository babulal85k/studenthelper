import { CollectorType } from '@prisma/client';
import {
  CollectorContext,
  CollectorFetchResult,
  SourceCollectorAdapter,
} from '../base/collector.interface';
import { collectFromOfficialPortal } from '../base/portal-parser.helper';

/**
 * All-India State Police Recruitment Board Collector.
 * Covers CG Police, MP Police, UPPRPB, Bihar CSBC, Rajasthan Police, Maharashtra Police, etc.
 * Extracts Constable, Sub-Inspector (SI), PET/PST schedules, Admit Cards, Written Results, and DV lists.
 */
export class StatePolicePortalCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'STATE_POLICE_PORTAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: context.authorityCode || 'STATE_POLICE',
      keywordRegex:
        /(constable|sub[\s-]?inspector|\bsi\b|police|platoon|armed\s*force|pet\b|pst\b|physical|running|written\s*exam|admit\s*card|result|merit|document\s*verification|medical|recruitment|bharti|vacancy|corrigendum)/i,
      referenceRegex: /\b(?:Advt\.?\s*No\.?|PRPB|CSBC|No\.?)\s*[A-Z0-9-]{1,12}\/20\d{2}\b/i,
      allowedHostSuffixes: ['gov.in', 'nic.in'],
      defaultStateCodes: [context.stateCode || 'IN'],
    });
  }
}
