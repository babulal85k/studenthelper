import { BadRequestException } from '@nestjs/common';
import { VerificationState } from '@prisma/client';
import {
  parseRssOrAtomXml,
  SourcesService,
  validateOfficialHttpsUrl,
} from '../src/modules/sources/sources.module';
import { PrismaService } from '../src/prisma/prisma.service';

describe('SourcesService & Official Adapters', () => {
  const mockPrisma = {
    recruitment: { findUnique: jest.fn(), create: jest.fn() },
  } as unknown as PrismaService;

  it('enforces HTTPS on official source URLs', () => {
    expect(() => validateOfficialHttpsUrl('http://insecure.gov.in/rss')).toThrow(BadRequestException);
    expect(validateOfficialHttpsUrl('https://upsc.gov.in/rss.xml').protocol).toBe('https:');
  });

  it('parses RSS and Atom feeds into structured notice drafts', () => {
    const sampleRss = `
      <rss version="2.0">
        <channel>
          <item>
            <title>Combined Graduate Level Examination Notice</title>
            <link>https://ssc.gov.in/notice/cgl.pdf</link>
            <guid>ssc-cgl-2026</guid>
          </item>
        </channel>
      </rss>
    `;
    const drafts = parseRssOrAtomXml(sampleRss);
    expect(drafts).toHaveLength(1);
    expect(drafts[0].title).toBe('Combined Graduate Level Examination Notice');
    expect(drafts[0].noticeUrl).toBe('https://ssc.gov.in/notice/cgl.pdf');
    expect(drafts[0].referenceNumber).toMatch(/^SRC-/);
  });

  it('forbids inserting ingested drafts directly as VERIFIED or PUBLISHED', async () => {
    const service = new SourcesService(mockPrisma);

    await expect(
      service.upsertExtractedDraft({
        authorityId: 'auth-1',
        categoryId: 'cat-1',
        referenceNumber: 'REF-1',
        title: 'Test Notice',
        noticeUrl: 'https://ssc.gov.in/test.pdf',
        stateCodes: ['IN'],
        initialState: VerificationState.PUBLISHED,
      }),
    ).rejects.toThrow(BadRequestException);
  });
});
