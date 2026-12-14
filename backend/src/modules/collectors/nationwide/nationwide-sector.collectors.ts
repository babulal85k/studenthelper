import { CollectorType } from '@prisma/client';
import {
  CollectorContext,
  CollectorFetchResult,
  SourceCollectorAdapter,
} from '../base/collector.interface';
import { collectFromOfficialPortal } from '../base/portal-parser.helper';

/**
 * Banking & Public Sector Insurance Collector (IBPS, SBI, RBI, NABARD, LIC, RRB Banks).
 */
export class BankingPortalCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'BANKING_PORTAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: context.authorityCode || 'BANKING',
      keywordRegex:
        /(crp|po\/mt|clerk|specialist\s*officer|grade\s*[ab]|assistant|apprentice|probationary\s*officer|recruitment|advertisement|notification|call\s*letter|admit\s*card|result|score\s*card|cut[\s-]?off|interview|prelims|mains|corrigendum)/i,
      referenceRegex:
        /\b(?:CRP[\s-]*[A-Z0-9/-]{2,20}|CRPD\/[A-Z0-9/-]{3,25}|Advt\.?\s*No\.?\s*[A-Z0-9/-]{2,25})\b/i,
      allowedHostSuffixes: ['ibps.in', 'sbi.co.in', 'rbi.org.in', 'nabard.org', 'licindia.in', 'gov.in', 'nic.in', 'org.in'],
      defaultStateCodes: [context.stateCode || 'IN'],
    });
  }
}

/**
 * Defence & Paramilitary Collector (Indian Army, Navy, IAF AFCAT, ICG, CAPF, DRDO).
 */
export class DefencePortalCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'DEFENCE_PORTAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: context.authorityCode || 'DEFENCE',
      keywordRegex:
        /(agniveer|afcat|nda|cds|capf|coast\s*guard|navik|yantrik|ceptam|ssc\s*tech|tgc|ssr|mr\b|recruitment|rally|notification|advt|admit\s*card|call\s*letter|result|merit\s*list|ssb|interview|corrigendum|postpone)/i,
      referenceRegex:
        /\b(?:AFCAT[\s-]*\d{2}\/20\d{2}|CEPTAM[\s-]*\d{1,2}|CGEPT[\s-]*\d{2}\/20\d{2}|Advt\.?\s*No\.?\s*[A-Z0-9/-]{2,25})\b/i,
      allowedHostSuffixes: ['gov.in', 'nic.in', 'cdac.in'],
      defaultStateCodes: [context.stateCode || 'IN'],
    });
  }
}

/**
 * State Staff Selection Commissions Collector (UPSSSC, BSSC, HSSC, RSSB, OSSSC, UKSSSC, JSSC, WBSSC).
 */
export class StateSscPortalCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'STATE_SSC_PORTAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: context.authorityCode || 'STATE_SSC',
      keywordRegex:
        /(pet\b|cet\b|lekhpal|patwari|junior\s*assistant|clerk|combined|graduate|inter\s*level|advt|advertisement|recruitment|notification|admit\s*card|answer\s*key|result|merit\s*list|document\s*verification|corrigendum|postpone|cancel|vigyapan)/i,
      referenceRegex:
        /\b(?:Advt\.?\s*No\.?|Advertisement\s*No\.?|No\.?)\s*[A-Z0-9-]{1,12}\/20\d{2}(?:\/[A-Z0-9-]+)?\b/i,
      allowedHostSuffixes: ['gov.in', 'nic.in'],
      defaultStateCodes: [context.stateCode || 'IN'],
    });
  }
}

/**
 * Central & State Forest Department Collector (Forest Guard, Forester, Range Officer, IFS, Wildlife).
 */
export class ForestDeptPortalCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'FOREST_DEPT_PORTAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: context.authorityCode || 'FOREST',
      keywordRegex:
        /(forest\s*guard|van\s*rakshak|forester|vanpal|range\s*officer|ranger|wildlife|forest\s*service|acf|recruitment|vacancy|notification|advt|physical|pet|pst|admit\s*card|result|merit\s*list|corrigendum)/i,
      referenceRegex:
        /\b(?:Advt\.?\s*No\.?|Notification\s*No\.?|No\.?)\s*[A-Z0-9-]{1,12}\/20\d{2}\b/i,
      allowedHostSuffixes: ['gov.in', 'nic.in'],
      defaultStateCodes: [context.stateCode || 'IN'],
    });
  }
}

/**
 * Health, Medical & Nursing Department Collector (AIIMS, ESIC, NHM, NORCET, Staff Nurse, CHO, Medical Officer).
 */
export class HealthDeptPortalCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'HEALTH_DEPT_PORTAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: context.authorityCode || 'HEALTH',
      keywordRegex:
        /(norcet|nursing\s*officer|staff\s*nurse|cho\b|community\s*health|medical\s*officer|pharmacist|lab\s*technician|anm|gnm|paramedical|aiims|esic|nhm|recruitment|vacancy|notification|admit\s*card|result|merit\s*list|counselling|corrigendum)/i,
      referenceRegex:
        /\b(?:NORCET[\s-]*\d{1,2}|Advt\.?\s*No\.?\s*[A-Z0-9/-]{2,25}|Notice\s*No\.?\s*[A-Z0-9/-]{2,25})\b/i,
      allowedHostSuffixes: ['gov.in', 'nic.in', 'ac.in'],
      defaultStateCodes: [context.stateCode || 'IN'],
    });
  }
}

/**
 * Engineering, Technical & Departmental PSU Collector (ISRO, BARC, ONGC, NTPC, BHEL, State JE/AE).
 */
export class EngineeringTechnicalPortalCollector implements SourceCollectorAdapter {
  readonly adapterKey = 'ENGINEERING_TECHNICAL_PORTAL';
  readonly collectorType = CollectorType.AUTHORIZED_WEBSITE_MONITOR;

  collect(context: CollectorContext): Promise<CollectorFetchResult> {
    return collectFromOfficialPortal(context, {
      authorityPrefix: context.authorityCode || 'ENGINEERING',
      keywordRegex:
        /(scientist|engineer|junior\s*engineer|assistant\s*engineer|\bje\b|\bae\b|gate\s*20\d{2}|graduate\s*trainee|executive\s*trainee|technical\s*assistant|technician|diploma|apprentice|iti\b|recruitment|advertisement|notification|admit\s*card|answer\s*key|result|corrigendum)/i,
      referenceRegex:
        /\b(?:Advt\.?\s*No\.?|ICRB|BARC|Notification\s*No\.?)\s*[A-Z0-9/-]{2,30}\b/i,
      allowedHostSuffixes: ['gov.in', 'nic.in', 'co.in', 'org.in', 'ac.in', 'ongcindia.com', 'bhel.in'],
      defaultStateCodes: [context.stateCode || 'IN'],
    });
  }
}
