import { CollectorType } from '@prisma/client';
import {
  CollectorContext,
  CollectorFetchResult,
  SourceCollectorAdapter,
} from '../base/collector.interface';
import { collectFromOfficialPortal } from '../base/portal-parser.helper';

/**
 * Chhattisgarh Professional Examination Board (CG Vyapam) Official Collector.
 * Covers vyapam.cgstate.gov.in recruitment notices, PET/PPT/TET, model answers, admit cards, and results.
 */
export class CgVyapamOfficialCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'CG_VYAPAM_OFFICIAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: 'CGVYAPAM',
      keywordRegex:
        /(recruitment|exam|pariksha|bharti|model\s*answer|answer\s*key|admit\s*card|pravesh\s*patra|result|merit|hostel\s*warden|patwari|teacher|tet\b|police|notice|vigyapan|vibhagiya|press\s*release)/i,
      referenceRegex: /\b(?:CGVYAPAM|VYAPAM|EXAM|BHARTI|ADVT)[-\s.]*[A-Z0-9/]{3,20}\b/i,
      allowedHostSuffixes: ['cgstate.gov.in', 'cg.gov.in'],
      defaultStateCodes: ['CG'],
    });
  }
}
