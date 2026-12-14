import { CollectorType } from '@prisma/client';
import {
  AccessPolicyBlockedError,
  CollectorContext,
  CompliantHttpFetcherPort,
} from '../src/modules/collectors/base/collector.interface';
import { CollectorRegistryService } from '../src/modules/collectors/base/collector-registry.service';

/**
 * Clearly labelled test fixtures verifying all Milestone 4 official collector adapters.
 * Never used as production recruitment data.
 */
describe('Official Source Collectors — Fixture Suite (Milestone 4)', () => {
  const registry = new CollectorRegistryService();

  function mockFetcher(body: string, contentType = 'text/html'): CompliantHttpFetcherPort {
    return {
      fetchText: jest.fn().mockResolvedValue({
        status: 200,
        notModified: false,
        body,
        contentType,
        etag: '"fixture-v1"',
        lastModified: null,
      }),
    };
  }

  function buildCtx(overrides: Partial<CollectorContext>): CollectorContext {
    return {
      sourceId: 'fixture-source',
      authorityCode: 'SSC',
      authorityName: 'Staff Selection Commission',
      stateCode: 'IN',
      sourceCategory: 'CENTRAL',
      endpointUrl: 'https://ssc.gov.in/home/notice-board',
      accessPolicy: 'PUBLIC_OFFICIAL_HTTPS_NO_BYPASS',
      fetcher: mockFetcher(''),
      ...overrides,
    };
  }

  it('registers all 9 official Milestone 4 collector adapters', () => {
    const keys = registry.listRegisteredKeys().map((k) => k.adapterKey);
    expect(keys).toEqual(
      expect.arrayContaining([
        'SSC_OFFICIAL',
        'UPSC_OFFICIAL',
        'RRB_OFFICIAL',
        'CG_VYAPAM_OFFICIAL',
        'CGPSC_OFFICIAL',
        'MPESB_OFFICIAL',
        'MPPSC_OFFICIAL',
        'PIB_RSS',
        'APPROVED_NEWS_RSS',
      ]),
    );
  });

  it('SSC_OFFICIAL parses notice HTML and extracts PDF + notice reference', async () => {
    const adapter = registry.resolve('SSC_OFFICIAL', CollectorType.AUTHORIZED_WEBSITE_MONITOR)!;
    const fixtureHtml = `
      <ul>
        <li><a href="/api/attachment/uploads/notice_cgl_2026.pdf">Notice of Combined Graduate Level Examination CGL 2026 (15-05-2026)</a></li>
        <li><a href="/api/attachment/uploads/chsl_key.pdf">Tentative Answer Key for CHSL Tier I Examination 2026</a></li>
        <li><a href="https://unrelated-third-party.example.com/ad.pdf">External promo ignored</a></li>
      </ul>
    `;
    const res = await adapter.collect(buildCtx({ fetcher: mockFetcher(fixtureHtml) }));
    expect(res.candidates).toHaveLength(2);
    expect(res.candidates[0].noticeType).toBe('RECRUITMENT');
    expect(res.candidates[0].documents[0].mimeType).toBe('application/pdf');
    expect(res.candidates[0].publishedAt?.toISOString().slice(0, 10)).toBe('2026-05-15');
    expect(res.candidates[1].noticeType).toBe('ANSWER_KEY');
  });

  it('UPSC_OFFICIAL parses examination notices and e-Admit Cards', async () => {
    const adapter = registry.resolve('UPSC_OFFICIAL', CollectorType.AUTHORIZED_WEBSITE_MONITOR)!;
    const fixtureHtml = `
      <a href="/sites/default/files/Exam-Notice-05-2026-CSP.pdf">Exam Notice No. 05/2026-CSP: Civil Services (Preliminary) Examination 2026</a>
      <a href="/e-admit-cards/nda-2026">e-Admit Card: NDA & NA Examination 2026</a>
    `;
    const res = await adapter.collect(
      buildCtx({
        authorityCode: 'UPSC',
        authorityName: 'UPSC',
        endpointUrl: 'https://upsc.gov.in/whats-new',
        fetcher: mockFetcher(fixtureHtml),
      }),
    );
    expect(res.candidates).toHaveLength(2);
    expect(res.candidates[0].referenceNumber).toContain('UPSC-');
    expect(res.candidates[1].noticeType).toBe('ADMIT_CARD');
  });

  it('RRB_OFFICIAL extracts CEN numbers and railway recruitment circulars', async () => {
    const adapter = registry.resolve('RRB_OFFICIAL', CollectorType.AUTHORIZED_WEBSITE_MONITOR)!;
    const fixtureHtml = `
      <a href="/uploads/CEN_02_2026_NTPC.pdf">CEN 02/2026 - Non-Technical Popular Categories (NTPC) Graduate Posts</a>
      <a href="/uploads/alp_result.pdf">CEN 01/2026 Final Result and Cutoff Marks for ALP CBT-2</a>
    `;
    const res = await adapter.collect(
      buildCtx({
        authorityCode: 'RRB_BILASPUR',
        authorityName: 'RRB Bilaspur',
        stateCode: 'CG',
        endpointUrl: 'https://rrbbilaspur.gov.in/',
        fetcher: mockFetcher(fixtureHtml),
      }),
    );
    expect(res.candidates).toHaveLength(2);
    expect(res.candidates[0].referenceNumber).toContain('CEN');
    expect(res.candidates[0].stateCodes).toEqual(['CG']);
    expect(res.candidates[1].noticeType).toBe('RESULT');
  });

  it('CG_VYAPAM_OFFICIAL and CGPSC_OFFICIAL parse Chhattisgarh official portals', async () => {
    const vyapam = registry.resolve('CG_VYAPAM_OFFICIAL', CollectorType.AUTHORIZED_WEBSITE_MONITOR)!;
    const vyapamHtml = `
      <a href="/sites/default/files/hostel_warden_2026.pdf">Press Release: Hostel Warden Recruitment Exam 2026 Notice</a>
      <a href="/sites/default/files/tet_model_answer.pdf">Model Answer Key for CG TET Examination 2026</a>
    `;
    const vRes = await vyapam.collect(
      buildCtx({
        authorityCode: 'CGVYAPAM',
        authorityName: 'CG Vyapam',
        stateCode: 'CG',
        sourceCategory: 'CHHATTISGARH',
        endpointUrl: 'https://vyapam.cgstate.gov.in/',
        fetcher: mockFetcher(vyapamHtml),
      }),
    );
    expect(vRes.candidates).toHaveLength(2);
    expect(vRes.candidates[0].stateCodes).toEqual(['CG']);
    expect(vRes.candidates[1].noticeType).toBe('ANSWER_KEY');

    const cgpsc = registry.resolve('CGPSC_OFFICIAL', CollectorType.AUTHORIZED_WEBSITE_MONITOR)!;
    const cgpscHtml = `
      <a href="/pdf/Advertisement/ADV_SSE_2026.pdf">Advt. No. 08/2026 State Service Examination Recruitment Notification</a>
    `;
    const cRes = await cgpsc.collect(
      buildCtx({
        authorityCode: 'CGPSC',
        authorityName: 'CGPSC',
        stateCode: 'CG',
        sourceCategory: 'CHHATTISGARH',
        endpointUrl: 'https://psc.cg.gov.in/htm/Advertisement.htm',
        fetcher: mockFetcher(cgpscHtml),
      }),
    );
    expect(cRes.candidates).toHaveLength(1);
    expect(cRes.candidates[0].referenceNumber).toContain('CGPSC-');
    expect(cRes.candidates[0].documents).toHaveLength(1);
  });

  it('MPESB_OFFICIAL and MPPSC_OFFICIAL parse Madhya Pradesh official portals', async () => {
    const mpesb = registry.resolve('MPESB_OFFICIAL', CollectorType.AUTHORIZED_WEBSITE_MONITOR)!;
    const mpesbHtml = `
      <a href="/Rulebooks/RB_2026/Group2_SubGroup4_Rulebook.pdf">Rulebook: Group-2 Sub Group-4 Combined Recruitment Test 2026</a>
      <a href="/tacs/police_2026">Test Admit Card - MP Police Constable Recruitment 2026</a>
    `;
    const eRes = await mpesb.collect(
      buildCtx({
        authorityCode: 'MPESB',
        authorityName: 'MPESB',
        stateCode: 'MP',
        sourceCategory: 'MADHYA_PRADESH',
        endpointUrl: 'https://esb.mp.gov.in/e_default.html',
        fetcher: mockFetcher(mpesbHtml),
      }),
    );
    expect(eRes.candidates).toHaveLength(2);
    expect(eRes.candidates[0].stateCodes).toEqual(['MP']);
    expect(eRes.candidates[1].noticeType).toBe('ADMIT_CARD');

    const mppsc = registry.resolve('MPPSC_OFFICIAL', CollectorType.AUTHORIZED_WEBSITE_MONITOR)!;
    const mppscHtml = `
      <a href="/uploads/advertisement/Advt_04_2026.pdf">Advt. No. 04/2026 State Service & State Forest Service Examination</a>
      <a href="/uploads/corrigendum/Corr_04_2026.pdf">Corrigendum: Last Date Extended for State Service Exam 2026</a>
    `;
    const mRes = await mppsc.collect(
      buildCtx({
        authorityCode: 'MPPSC',
        authorityName: 'MPPSC',
        stateCode: 'MP',
        sourceCategory: 'MADHYA_PRADESH',
        endpointUrl: 'https://mppsc.mp.gov.in/whatsnew',
        fetcher: mockFetcher(mppscHtml),
      }),
    );
    expect(mRes.candidates).toHaveLength(2);
    expect(mRes.candidates[1].noticeType).toBe('CORRECTION');
  });

  it('PIB_RSS and APPROVED_NEWS_RSS parse RSS feeds with copyright-safe short attribution', async () => {
    const rssXml = `
      <rss version="2.0"><channel>
        <item>
          <title>Cabinet approves National Apprenticeship &amp; Youth Employment Scheme 2026</title>
          <link>https://pib.gov.in/PressReleasePage.aspx?PRID=2026001</link>
          <pubDate>Sun, 13 Dec 2026 08:00:00 GMT</pubDate>
        </item>
      </channel></rss>
    `;

    const pib = registry.resolve('PIB_RSS', CollectorType.RSS)!;
    const pRes = await pib.collect(
      buildCtx({
        authorityCode: 'PIB',
        authorityName: 'Press Information Bureau',
        sourceCategory: 'NEWS',
        endpointUrl: 'https://pib.gov.in/RssMain.aspx?ModId=6&Lang=1&Regid=3',
        fetcher: mockFetcher(rssXml, 'application/rss+xml'),
      }),
    );
    expect(pRes.candidates).toHaveLength(1);
    expect(pRes.candidates[0].rawSummary).toContain('pib.gov.in');

    const news = registry.resolve('APPROVED_NEWS_RSS', CollectorType.RSS)!;
    const nRes = await news.collect(
      buildCtx({
        authorityCode: 'NEWS_PARTNER',
        authorityName: 'Authorized Regional Education Desk',
        sourceCategory: 'NEWS',
        endpointUrl: 'https://news.example.gov.in/rss.xml',
        fetcher: mockFetcher(rssXml, 'application/rss+xml'),
      }),
    );
    expect(nRes.candidates).toHaveLength(1);
    expect(nRes.candidates[0].rawSummary!.length).toBeLessThanOrEqual(320);
    expect(nRes.candidates[0].rawSummary).toContain('Source: Authorized Regional Education Desk');
  });

  it('propagates AccessPolicyBlockedError without bypassing CAPTCHA/403 walls', async () => {
    const adapter = registry.resolve('SSC_OFFICIAL', CollectorType.AUTHORIZED_WEBSITE_MONITOR)!;
    const blockedFetcher: CompliantHttpFetcherPort = {
      fetchText: jest
        .fn()
        .mockRejectedValue(new AccessPolicyBlockedError('HTTP 403', 403, 'HTTP_403')),
    };
    await expect(adapter.collect(buildCtx({ fetcher: blockedFetcher }))).rejects.toThrow(
      AccessPolicyBlockedError,
    );
  });
});
