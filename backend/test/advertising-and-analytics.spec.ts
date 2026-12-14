import { BadRequestException } from '@nestjs/common';
import {
  AdvertisingService,
  isForbiddenAdPlacement,
} from '../src/modules/advertising/advertising.module';
import {
  AnalyticsService,
  assertPrivacySafeAnalyticsPayload,
} from '../src/modules/analytics/analytics.module';

describe('Advertising Policy & Privacy-Safe Analytics', () => {
  it('blocks ad placements on photo editor, scanner, PDF tools, vault, and export surfaces', () => {
    expect(isForbiddenAdPlacement('PHOTO_STUDIO')).toBe(true);
    expect(isForbiddenAdPlacement('DOCUMENT_SCANNER')).toBe(true);
    expect(isForbiddenAdPlacement('PDF_WORKSTATION')).toBe(true);
    expect(isForbiddenAdPlacement('FILE_EXPORT')).toBe(true);
    expect(isForbiddenAdPlacement('OFFICIAL_NOTICE_DOWNLOAD')).toBe(true);
    expect(isForbiddenAdPlacement('JOBS_FEED_NATIVE')).toBe(false);
  });

  it('AdvertisingService strips any forbidden placement even if present in DB', async () => {
    const prismaMock = {
      advertisementSetting: {
        findMany: jest.fn().mockResolvedValue([
          { placementKey: 'JOBS_FEED_NATIVE', enabled: true, testMode: true, frequencyCapHr: 3 },
          { placementKey: 'PDF_WORKSTATION_EXPORT', enabled: true, testMode: true, frequencyCapHr: 1 },
        ]),
      },
      advertisementCampaign: { count: jest.fn().mockResolvedValue(1) },
    };
    const auditMock = { record: jest.fn() };

    const service = new AdvertisingService(prismaMock as never, auditMock as never);
    const config = await service.getPublicConfig('ANDROID');
    expect(config.placements).toHaveLength(1);
    expect(config.placements[0].placementKey).toBe('JOBS_FEED_NATIVE');
    expect(config.blockedToolSurfaces).toContain('PHOTO_STUDIO');
    expect(config.blockedToolSurfaces).toContain('PDF_WORKSTATION');
  });

  it('AnalyticsService rejects document contents, vault keys, and Aadhaar/PAN patterns while accepting safe screen views', () => {
    const analytics = new AnalyticsService();

    expect(
      analytics.recordEvent({
        eventName: 'jobs_feed_viewed',
        platform: 'ANDROID',
        properties: { stateCode: 'CG', filterCount: 2 },
      }),
    ).toEqual({ accepted: true, eventName: 'jobs_feed_viewed' });

    expect(() =>
      assertPrivacySafeAnalyticsPayload('vault_document_opened', { title: 'marksheet' }),
    ).toThrow(BadRequestException);

    expect(() =>
      assertPrivacySafeAnalyticsPayload('profile_updated', { note: 'My ID is 1234 5678 9012' }),
    ).toThrow(BadRequestException);

    expect(() =>
      assertPrivacySafeAnalyticsPayload('profile_updated', { code: 'ABCDE1234F' }),
    ).toThrow(BadRequestException);
  });
});
