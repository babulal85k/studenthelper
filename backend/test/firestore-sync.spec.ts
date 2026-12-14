import { CollectorType } from '@prisma/client';
import {
  mapCandidateToDiscoveredRadarItem,
  ScheduledSourceTarget,
} from '../scripts/collect-to-firestore';
import { FirestoreSyncService } from '../src/modules/firestore-sync/firestore-sync.module';

describe('Firebase Cloud Firestore Sync & Automated Collector Safety', () => {
  it('reports FIREBASE_ADMIN_UNCONFIGURED honestly when service account credentials are not set', async () => {
    const sync = new FirestoreSyncService(
      {} as never,
      { getFirestore: () => null } as never,
      { getLiveRadarFeed: jest.fn() } as never,
    );

    expect(sync.getStatus()).toEqual({
      configured: false,
      status: 'FIREBASE_ADMIN_UNCONFIGURED',
    });

    const pushRes = await sync.pushAllVerifiedToFirestore();
    expect(pushRes.synced).toBe(false);
    expect(pushRes.reason).toBe('FIREBASE_ADMIN_UNCONFIGURED');
  });

  it('always marks automated collector discoveries as DISCOVERED with isOfficiallyVerified=false', () => {
    const target: ScheduledSourceTarget = {
      sourceId: 'auto-cgpsc',
      authorityCode: 'CGPSC',
      authorityName: 'Chhattisgarh Public Service Commission',
      stateCode: 'CG',
      sourceCategory: 'RECRUITMENT',
      adapterKey: 'CGPSC_OFFICIAL',
      collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
      endpointUrl: 'https://psc.cg.gov.in',
    };

    const item = mapCandidateToDiscoveredRadarItem(
      target,
      {
        referenceNumber: 'CGPSC-01-2026',
        title: 'State Service Examination 2026 Notice',
        noticeUrl: 'https://psc.cg.gov.in/notice.pdf',
        noticeType: 'RECRUITMENT',
        stateCodes: ['CG'],
        documents: [],
        contentHash: 'abcdef1234567890abcdef1234567890',
      },
      '2026-06-15T10:00:00.000Z',
    );

    expect(item.statusBadge).toBe('DISCOVERED');
    expect(item.isOfficiallyVerified).toBe(false);
    expect(item.authorityCode).toBe('CGPSC');
    expect(item.stateCodes).toEqual(['CG']);
    expect(item.note).toContain('awaiting human verification');
  });
});
