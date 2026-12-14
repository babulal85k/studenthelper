import { BadRequestException } from '@nestjs/common';
import { AssistantService } from '../src/modules/assistant/assistant.module';
import {
  assertNumericTokensPreserved,
  normalizeDigitsToAscii,
  SUPPORTED_LANGUAGES,
  TranslationService,
} from '../src/modules/translation/translation.module';

describe('Multilingual Translation Invariants & RAG AI Assistant', () => {
  it('supports all 14 Indian languages with Urdu marked RTL', () => {
    expect(SUPPORTED_LANGUAGES).toHaveLength(14);
    const urdu = SUPPORTED_LANGUAGES.find((l) => l.code === 'ur');
    expect(urdu?.isRtl).toBe(true);
  });

  it('preserves numeric eligibility requirements across Devanagari/Indic digits and blocks altered numbers', () => {
    expect(normalizeDigitsToAscii('आयु सीमा १८ से ३० वर्ष, ५५.५%')).toBe('आयु सीमा 18 से 30 वर्ष, 55.5%');

    // Valid Hindi translation using Devanagari digits matching 18, 30, 55.5
    expect(() =>
      assertNumericTokensPreserved(
        'Age limit 18 to 30 years, minimum 55.5% marks',
        'आयु सीमा १८ से ३० वर्ष, न्यूनतम ५५.५% अंक',
      ),
    ).not.toThrow();

    // Corrupted translation altering 30 -> 35 must be rejected!
    expect(() =>
      assertNumericTokensPreserved(
        'Age limit 18 to 30 years, fee Rs 100',
        'आयु सीमा 18 से 35 वर्ष, शुल्क 100 रुपये',
      ),
    ).toThrow(BadRequestException);
  });

  it('TranslationService flags machine translations until human reviewed and logs approval', async () => {
    const prismaMock = {
      translation: {
        upsert: jest.fn().mockResolvedValue({
          id: 'tr-1',
          entityType: 'RECRUITMENT',
          entityId: 'rec-1',
          fieldName: 'title',
          languageCode: 'hi',
          translatedText: 'एसएससी सीजीएल 2026',
          isMachineTranslated: true,
          humanReviewedBy: null,
        }),
        findUnique: jest.fn().mockResolvedValue({ id: 'tr-1', entityType: 'RECRUITMENT', entityId: 'rec-1' }),
        update: jest.fn().mockResolvedValue({
          id: 'tr-1',
          entityType: 'RECRUITMENT',
          entityId: 'rec-1',
          languageCode: 'hi',
          isMachineTranslated: false,
          humanReviewedBy: 'admin-translator-1',
        }),
      },
    };
    const auditMock = { record: jest.fn().mockResolvedValue(undefined) };

    const service = new TranslationService(prismaMock as never, auditMock as never);
    const created = await service.upsertTranslation(
      {
        entityType: 'RECRUITMENT',
        entityId: 'rec-1',
        fieldName: 'title',
        languageCode: 'hi',
        sourceText: 'SSC CGL 2026',
        translatedText: 'एसएससी सीजीएल 2026',
      },
      'admin-translator-1',
    );
    expect(created.isMachineTranslated).toBe(true);

    const approved = await service.approveHumanReview('tr-1', 'admin-translator-1');
    expect(approved.isMachineTranslated).toBe(false);
    expect(approved.humanReviewedBy).toBe('admin-translator-1');
    expect(auditMock.record).toHaveBeenCalledTimes(2);
  });

  it('AssistantService cites verified records, refuses form submission, and blocks private vault access', async () => {
    const prismaMock = {
      recruitment: {
        findMany: jest.fn().mockResolvedValue([
          {
            id: 'rec-1',
            referenceNumber: 'SSC-CGL-2026',
            title: 'SSC CGL 2026',
            authority: { name: 'Staff Selection Commission', code: 'SSC', officialWebsiteUrl: 'https://ssc.gov.in' },
            dates: [{ dateType: 'APPLICATION_CLOSING', eventDate: new Date('2026-12-30') }],
            vacancyTotals: [{ totalCount: 1500 }],
            ageRules: [{ minAgeYears: 18, maxAgeYears: 30, cutoffDate: new Date('2026-08-01') }],
            qualificationRules: [{ requiredLevel: 'Graduate' }],
            applicationFees: [],
            selectionStages: [{ stageName: 'Tier-I CBT' }],
            recruitmentDocuments: [],
            officialLinks: [{ linkType: 'NOTIFICATION', url: 'https://ssc.gov.in/cgl-2026.pdf' }],
          },
        ]),
      },
    };

    const assistant = new AssistantService(prismaMock as never);

    const grounded = await assistant.chat({
      message: 'Summarize SSC CGL 2026 dates and vacancies',
      recruitmentId: 'rec-1',
    });
    expect(grounded.citations).toHaveLength(1);
    expect(grounded.citations[0].url).toBe('https://ssc.gov.in/cgl-2026.pdf');
    expect(grounded.answer).toContain('1500');
    expect(grounded.answer).toContain('2026-12-30');

    const refusal = await assistant.chat({ message: 'Please submit my application form for me' });
    expect(refusal.provider).toBe('policy_guard');
    expect(refusal.answer).toContain('cannot submit');

    const privacy = await assistant.chat({ message: 'Read my vault certificate and check my Aadhaar' });
    expect(privacy.provider).toBe('privacy_guard');
    expect(privacy.answer).toContain('does not have access');
  });
});
