import { BadRequestException } from '@nestjs/common';
import {
  CollectorType,
  SourceHealthStatus,
  SourceRunStatus,
  VerificationState,
} from '@prisma/client';
import {
  AccessPolicyBlockedError,
  classifyNoticeType,
  detectAccessBarrier,
  extractAnchorLinks,
} from '../src/modules/collectors/base/collector.interface';
import { CollectorRegistryService } from '../src/modules/collectors/base/collector-registry.service';
import { CollectorRunnerService } from '../src/modules/collectors/base/collector-runner.service';
import { assertSafeExternalHttpsUrl } from '../src/modules/collectors/base/http-fetch.client';

describe('Collector Framework, Security & Idempotent Runner (Milestone 3)', () => {
  it('blocks SSRF internal hosts and non-HTTPS URLs', () => {
    expect(() => assertSafeExternalHttpsUrl('http://ssc.gov.in/notices')).toThrow(BadRequestException);
    expect(() => assertSafeExternalHttpsUrl('https://127.0.0.1/admin')).toThrow(BadRequestException);
    expect(() => assertSafeExternalHttpsUrl('https://169.254.169.254/latest/meta-data')).toThrow(
      BadRequestException,
    );
    expect(() => assertSafeExternalHttpsUrl('https://192.168.1.5/feed')).toThrow(BadRequestException);
    expect(assertSafeExternalHttpsUrl('https://psc.cg.gov.in/htm/Advertisement.htm').hostname).toBe(
      'psc.cg.gov.in',
    );
  });

  it('detects CAPTCHA and 403 barriers without bypassing them', () => {
    expect(detectAccessBarrier(403, 'Forbidden')).toContain('HTTP_403');
    expect(detectAccessBarrier(429, 'Too many requests')).toContain('HTTP_429');
    expect(
      detectAccessBarrier(200, '<html><div class="g-recaptcha" data-sitekey="abc"></div></html>'),
    ).toContain('CAPTCHA');
    expect(detectAccessBarrier(200, '<html><body>SSC CGL 2026 Notice</body></html>')).toBeNull();
  });

  it('classifies notice types accurately and extracts HTTPS PDF/notice links', () => {
    expect(classifyNoticeType('Download Admit Card for CGPSC Prelims 2026')).toBe('ADMIT_CARD');
    expect(classifyNoticeType('Provisional Answer Key - SSC CHSL Tier I')).toBe('ANSWER_KEY');
    expect(classifyNoticeType('Final Merit List and Result Declared')).toBe('RESULT');
    expect(classifyNoticeType('Exam Postponed due to Administrative Reasons')).toBe('POSTPONEMENT');
    expect(classifyNoticeType('Corrigendum: Last Date Extended for MPPSC')).toBe('CORRECTION');

    const html = `
      <a href="/uploads/ssc_cgl_2026_notice.pdf">Combined Graduate Level Examination 2026 Notification</a>
      <a href="http://insecure.example.com/bad.pdf">Insecure link ignored</a>
      <a href="javascript:void(0)">JS link ignored</a>
    `;
    const links = extractAnchorLinks(html, 'https://ssc.gov.in/home/notice-board');
    expect(links).toHaveLength(1);
    expect(links[0].href).toBe('https://ssc.gov.in/uploads/ssc_cgl_2026_notice.pdf');
    expect(links[0].isPdf).toBe(true);
  });

  it('skips duplicate concurrent run when source lock is already held (SKIPPED_LOCKED)', async () => {
    const prisma = {
      source: {
        findUnique: jest.fn().mockResolvedValue({
          id: 'src-1',
          sourceName: 'SSC Notices',
          isActive: true,
          adapterType: 'AUTHORIZED_WEBSITE_MONITOR',
          collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
          endpointUrl: 'https://ssc.gov.in/home/notice-board',
          authority: { code: 'SSC', name: 'SSC', category: 'SSC', stateCode: 'IN' },
        }),
        updateMany: jest.fn().mockResolvedValue({ count: 0 }),
      },
      sourceRun: {
        create: jest.fn().mockResolvedValue({ id: 'run-skip-1' }),
      },
    };
    const registry = new CollectorRegistryService();
    const fetcher = { fetchText: jest.fn() };
    const runner = new CollectorRunnerService(prisma as never, registry, fetcher as never);

    const res = await runner.runSource('src-1');
    expect(res.status).toBe(SourceRunStatus.SKIPPED_LOCKED);
    expect(fetcher.fetchText).not.toHaveBeenCalled();
  });

  it('handles 304 Not Modified cleanly without re-creating notices or documents', async () => {
    const prisma = {
      source: {
        findUnique: jest.fn().mockResolvedValue({
          id: 'src-304',
          authorityId: 'auth-ssc',
          sourceName: 'SSC Notices',
          stateCode: 'IN',
          sourceCategory: 'CENTRAL',
          isActive: true,
          adapterType: 'AUTHORIZED_WEBSITE_MONITOR',
          collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
          endpointUrl: 'https://ssc.gov.in/home/notice-board',
          accessPolicy: 'PUBLIC_OFFICIAL_HTTPS',
          etag: '"v1"',
          lastModifiedHeader: null,
          consecutiveFailures: 0,
          authority: { code: 'SSC', name: 'SSC', category: 'SSC', stateCode: 'IN' },
        }),
        updateMany: jest.fn().mockResolvedValue({ count: 1 }),
        update: jest.fn().mockResolvedValue({}),
      },
      sourceRun: {
        create: jest.fn().mockResolvedValue({ id: 'run-304' }),
        update: jest.fn().mockResolvedValue({}),
      },
      recruitment: { create: jest.fn() },
    };

    const registry = new CollectorRegistryService();
    const fetcher = {
      fetchText: jest.fn().mockResolvedValue({
        status: 304,
        notModified: true,
        body: '',
        contentType: 'text/html',
        etag: '"v1"',
        lastModified: null,
      }),
    };
    const runner = new CollectorRunnerService(prisma as never, registry, fetcher as never);
    const res = await runner.runSource('src-304');

    expect(res.status).toBe(SourceRunStatus.SUCCESS);
    expect(res.notModified).toBe(true);
    expect(prisma.recruitment.create).not.toHaveBeenCalled();
    // Always releases lock
    expect(prisma.source.update).toHaveBeenCalledWith(
      expect.objectContaining({ data: expect.objectContaining({ isLocked: false }) }),
    );
  });

  it('queues discovered PDF notices strictly in DISCOVERED state (never VERIFIED/PUBLISHED)', async () => {
    const prisma = {
      source: {
        findUnique: jest.fn().mockResolvedValue({
          id: 'src-cgpsc',
          authorityId: 'auth-cgpsc',
          sourceName: 'CGPSC Notices',
          stateCode: 'CG',
          sourceCategory: 'CHHATTISGARH',
          isActive: true,
          adapterType: 'AUTHORIZED_WEBSITE_MONITOR',
          collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
          endpointUrl: 'https://psc.cg.gov.in/htm/Advertisement.htm',
          accessPolicy: 'PUBLIC_OFFICIAL_HTTPS',
          etag: null,
          lastModifiedHeader: null,
          consecutiveFailures: 0,
          authority: { code: 'CGPSC', name: 'CGPSC', category: 'STATE_PSC', stateCode: 'CG' },
        }),
        updateMany: jest.fn().mockResolvedValue({ count: 1 }),
        update: jest.fn().mockResolvedValue({}),
      },
      sourceRun: {
        create: jest.fn().mockResolvedValue({ id: 'run-cg-1' }),
        update: jest.fn().mockResolvedValue({}),
      },
      recruitmentCategory: {
        findFirst: jest.fn().mockResolvedValue({ id: 'cat-psc', slug: 'STATE_PSC' }),
      },
      recruitment: {
        findUnique: jest.fn().mockResolvedValue(null),
        create: jest.fn().mockResolvedValue({ id: 'rec-new-1' }),
      },
      verificationQueueItem: {
        upsert: jest.fn().mockResolvedValue({}),
      },
      sourceDocument: {
        findUnique: jest.fn().mockResolvedValue(null),
        create: jest.fn().mockResolvedValue({ id: 'doc-1' }),
      },
    };

    const registry = new CollectorRegistryService();
    const fetcher = {
      fetchText: jest.fn().mockResolvedValue({
        status: 200,
        notModified: false,
        body: `<html><a href="/pdf/Advertisement/ADV_SSE_2026.pdf">State Service Examination 2026 Recruitment Notification</a></html>`,
        contentType: 'text/html',
        etag: '"e2"',
        lastModified: null,
      }),
    };

    const runner = new CollectorRunnerService(prisma as never, registry, fetcher as never);
    const res = await runner.runSource('src-cgpsc');

    expect(res.status).toBe(SourceRunStatus.SUCCESS);
    expect(res.newItemsCount).toBe(1);
    expect(res.documentsDiscovered).toBe(1);
    expect(prisma.recruitment.create).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({
          verificationState: VerificationState.DISCOVERED,
        }),
      }),
    );
    expect(prisma.verificationQueueItem.upsert).toHaveBeenCalledTimes(1);
  });

  it('marks source BLOCKED and creates AdminAlert when access policy barrier is hit', async () => {
    const prisma = {
      source: {
        findUnique: jest.fn().mockResolvedValue({
          id: 'src-blocked',
          authorityId: 'auth-1',
          sourceName: 'Protected Portal',
          stateCode: 'IN',
          sourceCategory: 'CENTRAL',
          isActive: true,
          adapterType: 'AUTHORIZED_WEBSITE_MONITOR',
          collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
          endpointUrl: 'https://example.gov.in/notices',
          accessPolicy: 'PUBLIC_OFFICIAL_HTTPS',
          consecutiveFailures: 0,
          authority: { code: 'SSC', name: 'SSC', category: 'SSC', stateCode: 'IN' },
        }),
        updateMany: jest.fn().mockResolvedValue({ count: 1 }),
        update: jest.fn().mockResolvedValue({}),
      },
      sourceRun: {
        create: jest.fn().mockResolvedValue({ id: 'run-blk-1' }),
        update: jest.fn().mockResolvedValue({}),
      },
      adminAlert: {
        create: jest.fn().mockResolvedValue({ id: 'alert-1' }),
      },
    };

    const registry = new CollectorRegistryService();
    const fetcher = {
      fetchText: jest
        .fn()
        .mockRejectedValue(new AccessPolicyBlockedError('CAPTCHA detected', 403, 'CAPTCHA')),
    };
    const runner = new CollectorRunnerService(prisma as never, registry, fetcher as never);
    const res = await runner.runSource('src-blocked');

    expect(res.status).toBe(SourceRunStatus.BLOCKED_ACCESS_POLICY);
    expect(prisma.source.update).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({ healthStatus: SourceHealthStatus.BLOCKED }),
      }),
    );
    expect(prisma.adminAlert.create).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({ category: 'ACCESS_POLICY_BLOCKED' }),
      }),
    );
  });
});
