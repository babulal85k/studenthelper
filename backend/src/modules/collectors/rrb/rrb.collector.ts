import { CollectorType } from '@prisma/client';
import {
  CollectorContext,
  CollectorFetchResult,
  SourceCollectorAdapter,
} from '../base/collector.interface';
import { collectFromOfficialPortal } from '../base/portal-parser.helper';

/**
 * Railway Recruitment Boards (Central & Regional RRBs) Official Collector.
 * Extracts CEN (Centralised Employment Notice) identifiers, NTPC, Group D, ALP, JE, RPF notices.
 */
export class RrbOfficialCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'RRB_OFFICIAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: context.authorityCode || 'RRB',
      keywordRegex:
        /(cen\b|ntpc|alp\b|technician|group\s*d|level[-\s]*1|rpf\b|junior\s*engineer|paramedical|cbt|admit\s*card|e-call\s*letter|answer\s*key|result|cutoff|corrigendum|recruitment|notice)/i,
      referenceRegex: /\b(?:CEN|RRC)[-\s.]*(?:No\.?\s*)?[0-9]{1,2}\/20\d{2}\b/i,
      allowedHostSuffixes: ['gov.in', 'indianrailways.gov.in'],
      defaultStateCodes: [context.stateCode || 'IN'],
    });
  }
}
