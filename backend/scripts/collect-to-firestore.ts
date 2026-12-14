/**
 * StudentHelper Automated Official Collector -> Firebase Cloud Firestore Runner
 *
 * Runs cleanly on GitHub Actions (free tier cron) OR locally on PC with ZERO PostgreSQL needed.
 * - Uses the exact compliant official adapters (never bypasses CAPTCHAs, auth, or rate limits).
 * - Deduplicates notices by SHA-256 contentHash.
 * - Writes ONLY clearly marked `DISCOVERED` (isOfficiallyVerified: false) notices into
 *   `live_radar/latest` (merge: true), preserving any human-VERIFIED/PUBLISHED vacancies untouched.
 *
 * Usage:
 *   npm run collect:firestore -- --dry-run
 *   FIREBASE_SERVICE_ACCOUNT_JSON='{...}' npm run collect:firestore
 *   GOOGLE_APPLICATION_CREDENTIALS='C:\path\sa.json' npm run collect:firestore
 */
import { CollectorType } from '@prisma/client';
import * as admin from 'firebase-admin';
import * as fs from 'fs';
import * as path from 'path';
import {
  AccessPolicyBlockedError,
  CollectedNoticeCandidate,
  CollectorContext,
} from '../src/modules/collectors/base/collector.interface';
import { CollectorRegistryService } from '../src/modules/collectors/base/collector-registry.service';
import { CompliantHttpFetcher } from '../src/modules/collectors/base/http-fetch.client';

export interface ScheduledSourceTarget {
  sourceId: string;
  authorityCode: string;
  authorityName: string;
  stateCode: string;
  sourceCategory: string;
  adapterKey: string;
  collectorType: CollectorType;
  endpointUrl: string;
}

export const OFFICIAL_COLLECTOR_TARGETS: ScheduledSourceTarget[] = [
  {
    sourceId: 'auto-cgpsc',
    authorityCode: 'CGPSC',
    authorityName: 'Chhattisgarh Public Service Commission',
    stateCode: 'CG',
    sourceCategory: 'RECRUITMENT',
    adapterKey: 'CGPSC_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://psc.cg.gov.in',
  },
  {
    sourceId: 'auto-cgvyapam',
    authorityCode: 'CGVYAPAM',
    authorityName: 'Chhattisgarh Professional Examination Board',
    stateCode: 'CG',
    sourceCategory: 'RECRUITMENT',
    adapterKey: 'CG_VYAPAM_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://vyapam.cgstate.gov.in',
  },
  {
    sourceId: 'auto-ssc',
    authorityCode: 'SSC',
    authorityName: 'Staff Selection Commission',
    stateCode: 'IN',
    sourceCategory: 'RECRUITMENT',
    adapterKey: 'SSC_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://ssc.gov.in',
  },
  {
    sourceId: 'auto-upsc',
    authorityCode: 'UPSC',
    authorityName: 'Union Public Service Commission',
    stateCode: 'IN',
    sourceCategory: 'RECRUITMENT',
    adapterKey: 'UPSC_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://upsc.gov.in/whats-new',
  },
  {
    sourceId: 'auto-rrb-bilaspur',
    authorityCode: 'RRB_BILASPUR',
    authorityName: 'Railway Recruitment Board Bilaspur',
    stateCode: 'CG',
    sourceCategory: 'RECRUITMENT',
    adapterKey: 'RRB_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://rrbbilaspur.gov.in',
  },
  {
    sourceId: 'auto-mppsc',
    authorityCode: 'MPPSC',
    authorityName: 'Madhya Pradesh Public Service Commission',
    stateCode: 'MP',
    sourceCategory: 'RECRUITMENT',
    adapterKey: 'MPPSC_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://mppsc.mp.gov.in',
  },
  {
    sourceId: 'auto-mpesb',
    authorityCode: 'MPESB',
    authorityName: 'Madhya Pradesh Employees Selection Board',
    stateCode: 'MP',
    sourceCategory: 'RECRUITMENT',
    adapterKey: 'MPESB_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://esb.mp.gov.in',
  },
  {
    sourceId: 'auto-pib',
    authorityCode: 'PIB',
    authorityName: 'Press Information Bureau',
    stateCode: 'IN',
    sourceCategory: 'NEWS',
    adapterKey: 'PIB_RSS',
    collectorType: CollectorType.RSS,
    endpointUrl: 'https://pib.gov.in/RssMain.aspx?ModId=6&Lang=1&Regid=3',
  },
  {
    sourceId: 'auto-uppsc',
    authorityCode: 'UPPSC',
    authorityName: 'Uttar Pradesh Public Service Commission',
    stateCode: 'UP',
    sourceCategory: 'RECRUITMENT',
    adapterKey: 'STATE_PSC_PORTAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://uppsc.up.nic.in',
  },
];

export interface DiscoveredRadarEntry {
  id: string;
  title: string;
  authorityCode: string;
  authorityName: string;
  stateCodes: string[];
  statusBadge: 'DISCOVERED';
  isOfficiallyVerified: false;
  category: string;
  officialUrl: string;
  vacancyCount: null;
  closingDateIso: null;
  timestampIso: string;
  note: string;
}

export function mapCandidateToDiscoveredRadarItem(
  target: ScheduledSourceTarget,
  candidate: CollectedNoticeCandidate,
  nowIso: string,
): DiscoveredRadarEntry {
  return {
    id: candidate.contentHash.slice(0, 24),
    title: candidate.title.slice(0, 260),
    authorityCode: target.authorityCode,
    authorityName: target.authorityName,
    stateCodes: candidate.stateCodes.length > 0 ? candidate.stateCodes : [target.stateCode],
    statusBadge: 'DISCOVERED',
    isOfficiallyVerified: false,
    category: candidate.noticeType,
    officialUrl: candidate.noticeUrl,
    vacancyCount: null,
    closingDateIso: null,
    timestampIso: candidate.publishedAt ? candidate.publishedAt.toISOString() : nowIso,
    note: `Unverified official discovery (${candidate.referenceNumber}) — awaiting human verification`,
  };
}

function initFirebaseFirestoreOrNull(): admin.firestore.Firestore | null {
  const projectId = process.env.FIREBASE_PROJECT_ID || 'studenthelper-b6a8e';
  const inlineJson = process.env.FIREBASE_SERVICE_ACCOUNT_JSON?.trim();

  if (admin.apps.length > 0) {
    return admin.apps[0]!.firestore();
  }

  if (inlineJson) {
    const parsed = JSON.parse(inlineJson) as admin.ServiceAccount;
    const app = admin.initializeApp({
      projectId,
      credential: admin.credential.cert(parsed),
    });
    return app.firestore();
  }

  if (process.env.GOOGLE_APPLICATION_CREDENTIALS) {
    const app = admin.initializeApp({
      projectId,
      credential: admin.credential.applicationDefault(),
    });
    return app.firestore();
  }

  return null;
}

export async function runAutomatedCollection(dryRun: boolean) {
  const registry = new CollectorRegistryService();
  const fetcher = new CompliantHttpFetcher();
  const nowIso = new Date().toISOString();

  const seenHashes = new Set<string>();
  const discovered: DiscoveredRadarEntry[] = [];
  const healthReports: Array<{
    authorityCode: string;
    endpointUrl: string;
    status: string;
    itemsFound: number;
    message?: string;
  }> = [];

  for (const target of OFFICIAL_COLLECTOR_TARGETS) {
    const adapter = registry.resolve(target.adapterKey, target.collectorType);
    if (!adapter) continue;

    const ctx: CollectorContext = {
      sourceId: target.sourceId,
      authorityCode: target.authorityCode,
      authorityName: target.authorityName,
      stateCode: target.stateCode,
      sourceCategory: target.sourceCategory,
      endpointUrl: target.endpointUrl,
      accessPolicy: 'PUBLIC_OFFICIAL_HTTPS',
      fetcher,
    };

    try {
      const result = await adapter.collect(ctx);
      let added = 0;
      for (const candidate of result.candidates.slice(0, 15)) {
        if (seenHashes.has(candidate.contentHash)) continue;
        seenHashes.add(candidate.contentHash);
        discovered.push(mapCandidateToDiscoveredRadarItem(target, candidate, nowIso));
        added++;
      }
      healthReports.push({
        authorityCode: target.authorityCode,
        endpointUrl: target.endpointUrl,
        status: 'SUCCESS',
        itemsFound: added,
      });
    } catch (err) {
      const status =
        err instanceof AccessPolicyBlockedError ? 'BLOCKED_ACCESS_POLICY' : 'FAILED';
      const message = err instanceof Error ? err.message : String(err);
      healthReports.push({
        authorityCode: target.authorityCode,
        endpointUrl: target.endpointUrl,
        status,
        itemsFound: 0,
        message: message.slice(0, 220),
      });
    }
  }

  // Compute discovered state counts
  const stateDiscoveredCounts = new Map<string, number>();
  for (const item of discovered) {
    for (const sc of item.stateCodes) {
      stateDiscoveredCounts.set(sc, (stateDiscoveredCounts.get(sc) ?? 0) + 1);
    }
  }

  console.log(
    JSON.stringify(
      {
        event: 'automated_collection_complete',
        dryRun,
        timestampIso: nowIso,
        totalDiscovered: discovered.length,
        sources: healthReports,
      },
      null,
      2,
    ),
  );

  if (dryRun) {
    return { dryRun: true, totalDiscovered: discovered.length, healthReports };
  }

  const db = initFirebaseFirestoreOrNull();
  if (!db) {
    console.warn(
      'Skipping Firestore write: set FIREBASE_SERVICE_ACCOUNT_JSON or GOOGLE_APPLICATION_CREDENTIALS to push live discoveries to Firebase.',
    );
    return { dryRun: false, synced: false, totalDiscovered: discovered.length, healthReports };
  }

  // Merge ONLY discovered notices & timestamp into live_radar/latest — NEVER overwrite verified/published vacancies!
  await db
    .collection('live_radar')
    .doc('latest')
    .set(
      {
        generatedAtIso: nowIso,
        latestDiscoveredNotices: discovered.slice(0, 40),
        discoveredStateCounts: Object.fromEntries(stateDiscoveredCounts.entries()),
      },
      { merge: true },
    );

  await db.collection('live_radar').doc('collector_health').set({
    updatedAtIso: nowIso,
    totalDiscovered: discovered.length,
    sources: healthReports,
  });

  // Also ensure the 65 official authorities from shared/constants/authorities.json are mirrored in Firestore
  const authPath = path.resolve(__dirname, '../../shared/constants/authorities.json');
  if (fs.existsSync(authPath)) {
    const authorities = JSON.parse(fs.readFileSync(authPath, 'utf-8')) as Array<{
      code: string;
      name: string;
      category: string;
      stateCode: string;
      officialWebsiteUrl: string;
    }>;
    const batch = db.batch();
    for (const auth of authorities) {
      batch.set(
        db.collection('authorities').doc(auth.code),
        {
          id: auth.code,
          code: auth.code,
          name: auth.name,
          category: auth.category,
          stateCode: auth.stateCode,
          officialWebsiteUrl: auth.officialWebsiteUrl,
        },
        { merge: true },
      );
    }
    await batch.commit();
  }

  console.log(
    `Pushed ${discovered.length} DISCOVERED (unverified) official notices and collector health to Firebase Cloud Firestore.`,
  );
  return { dryRun: false, synced: true, totalDiscovered: discovered.length, healthReports };
}

if (require.main === module) {
  const dryRun = process.argv.includes('--dry-run');
  runAutomatedCollection(dryRun)
    .then(() => process.exit(0))
    .catch((err) => {
      console.error(err);
      process.exit(1);
    });
}
