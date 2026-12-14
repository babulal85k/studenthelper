import { CollectorType } from '@prisma/client';
import {
  CollectorContext,
  CollectorFetchResult,
  SourceCollectorAdapter,
} from '../base/collector.interface';
import { collectFromOfficialPortal } from '../base/portal-parser.helper';

/**
 * All-India State Public Service Commission (State PSC) & UT Recruitment Portal Collector.
 * Supports UPPSC, BPSC, RPSC, MPSC, TNPSC, KPSC, KERALAPSC, WBPSC, GPSC, OPSC, PPSC, HPSC,
 * HPPSC, JPSC, UKPSC, APPSC, APSC, TGPSC, JKPSC, GOAPSC, NPSC, SPSC, TPSC, and all UT boards.
 * Strictly enforces official .gov.in / .nic.in domains and never bypasses CAPTCHAs/auth.
 */
export class StatePscPortalCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'STATE_PSC_PORTAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: context.authorityCode || 'STATE_PSC',
      keywordRegex:
        /(advertisement|advt|recruitment|notification|combined\s*competitive|state\s*service|pcs\b|prelims|mains|interview|admit\s*card|hall\s*ticket|answer\s*key|result|merit\s*list|cut[\s-]?off|corrigendum|postpone|schedule|vacancy|vigyapan)/i,
      referenceRegex:
        /\b(?:Advt\.?\s*No\.?|Notification\s*No\.?|No\.?)\s*[A-Z0-9-]{1,12}\/20\d{2}(?:\/[A-Z0-9-]+)?\b/i,
      allowedHostSuffixes: ['gov.in', 'nic.in'],
      defaultStateCodes: [context.stateCode || 'IN'],
    });
  }
}
