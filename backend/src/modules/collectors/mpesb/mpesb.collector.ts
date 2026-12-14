import { CollectorType } from '@prisma/client';
import {
  CollectorContext,
  CollectorFetchResult,
  SourceCollectorAdapter,
} from '../base/collector.interface';
import { collectFromOfficialPortal } from '../base/portal-parser.helper';

/**
 * Madhya Pradesh Employees Selection Board (MPESB / formerly MPPEB) Official Collector.
 * Covers esb.mp.gov.in rulebooks, Group 1-5 exams, Police Constable, Patwari, TET, Admit Cards, Results.
 */
export class MpesbOfficialCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'MPESB_OFFICIAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: 'MPESB',
      keywordRegex:
        /(rulebook|rule\s*book|group[-\s]*[1-5]|police|constable|patwari|tet\b|teacher|vanrakshak|jail\s*prahari|admit\s*card|test\s*admit|result|answer\s*key|recruitment|selection\s*test|notice|amendment)/i,
      referenceRegex: /\b(?:MPESB|ESB|GROUP[- ]?[1-5]|PSTST|MPPST|PATWARI)[-\s.]*20\d{2}\b/i,
      allowedHostSuffixes: ['esb.mp.gov.in', 'mp.gov.in'],
      defaultStateCodes: ['MP'],
    });
  }
}
