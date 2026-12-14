import { BadRequestException, NotFoundException } from '@nestjs/common';
import { CollectorType, SourceHealthStatus, SourceRunStatus } from '@prisma/client';
import { SourcesService } from '../src/modules/sources/sources.module';

describe('Government Source Registry (Milestone 2)', () => {
  function createMockPrisma() {
    return {
      recruitmentAuthority: {
        findUnique: jest.fn(),
      },
      source: {
        findMany: jest.fn(),
        findUnique: jest.fn(),
        create: jest.fn(),
        update: jest.fn(),
        delete: jest.fn(),
      },
      sourceAdapter: {
        findMany: jest.fn(),
      },
      sourceRun: {
        findMany: jest.fn(),
      },
      adminAlert: {
        findMany: jest.fn(),
      },
    };
  }

  it('registers a configurable official HTTPS source and records an audit entry', async () => {
    const prisma = createMockPrisma();
    const audit = { record: jest.fn().mockResolvedValue(undefined) };
    prisma.recruitmentAuthority.findUnique.mockResolvedValue({
      id: 'auth-cgpsc',
      code: 'CGPSC',
      name: 'Chhattisgarh Public Service Commission',
      category: 'STATE_PSC',
      stateCode: 'CG',
    });
    prisma.source.create.mockResolvedValue({
      id: 'src-1',
      authorityId: 'auth-cgpsc',
      sourceName: 'CGPSC Official Notifications',
      stateCode: 'CG',
      sourceCategory: 'CHHATTISGARH',
      collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
      endpointUrl: 'https://psc.cg.gov.in/htm/Advertisement.htm',
      collectionIntervalMinutes: 20,
      isActive: true,
      healthStatus: SourceHealthStatus.UNKNOWN,
      authority: { code: 'CGPSC', name: 'Chhattisgarh Public Service Commission' },
    });

    const service = new SourcesService(prisma as never, audit as never);
    const created = await service.registerSource(
      {
        authorityCode: 'cgpsc',
        sourceName: 'CGPSC Official Notifications',
        stateCode: 'cg',
        sourceCategory: 'CHHATTISGARH',
        adapterType: 'CGPSC_OFFICIAL',
        collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
        endpointUrl: 'https://psc.cg.gov.in/htm/Advertisement.htm',
        collectionIntervalMinutes: 20,
      },
      'admin-1',
    );

    expect(created.id).toBe('src-1');
    expect(prisma.source.create).toHaveBeenCalledWith(
      expect.objectContaining({
        data: expect.objectContaining({
          stateCode: 'CG',
          collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
          collectionIntervalMinutes: 20,
        }),
      }),
    );
    expect(audit.record).toHaveBeenCalledWith(
      expect.objectContaining({
        adminId: 'admin-1',
        action: 'SOURCE_REGISTERED',
        entityId: 'src-1',
      }),
    );
  });

  it('rejects non-HTTPS source URLs', async () => {
    const prisma = createMockPrisma();
    const service = new SourcesService(prisma as never);
    await expect(
      service.registerSource({
        authorityCode: 'SSC',
        adapterType: 'SSC_OFFICIAL',
        endpointUrl: 'http://ssc.gov.in/insecure',
      }),
    ).rejects.toThrow(BadRequestException);
  });

  it('updates source interval and disables source with DISABLED health status', async () => {
    const prisma = createMockPrisma();
    const audit = { record: jest.fn().mockResolvedValue(undefined) };
    prisma.source.findUnique.mockResolvedValue({
      id: 'src-2',
      isActive: true,
      healthStatus: SourceHealthStatus.HEALTHY,
      endpointUrl: 'https://ssc.gov.in/home/notice-board',
    });
    prisma.source.update.mockResolvedValue({
      id: 'src-2',
      isActive: false,
      healthStatus: SourceHealthStatus.DISABLED,
      collectionIntervalMinutes: 60,
      collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    });

    const service = new SourcesService(prisma as never, audit as never);
    const updated = await service.updateSource(
      'src-2',
      { isActive: false, collectionIntervalMinutes: 60 },
      'admin-1',
    );

    expect(updated.isActive).toBe(false);
    expect(updated.healthStatus).toBe(SourceHealthStatus.DISABLED);
    expect(audit.record).toHaveBeenCalledWith(
      expect.objectContaining({ action: 'SOURCE_UPDATED', entityId: 'src-2' }),
    );
  });

  it('throws NotFoundException when updating unknown source', async () => {
    const prisma = createMockPrisma();
    prisma.source.findUnique.mockResolvedValue(null);
    const service = new SourcesService(prisma as never);

    await expect(service.updateSource('missing-id', { isActive: false })).rejects.toThrow(
      NotFoundException,
    );
  });

  it('computes real source health summary and collection success rate', async () => {
    const prisma = createMockPrisma();
    prisma.source.findMany.mockResolvedValue([
      { id: '1', isActive: true, healthStatus: SourceHealthStatus.HEALTHY },
      { id: '2', isActive: true, healthStatus: SourceHealthStatus.DEGRADED },
      { id: '3', isActive: true, healthStatus: SourceHealthStatus.FAILING },
      { id: '4', isActive: false, healthStatus: SourceHealthStatus.DISABLED },
    ]);
    prisma.sourceRun.findMany.mockResolvedValue([
      { id: 'r1', status: SourceRunStatus.SUCCESS },
      { id: 'r2', status: SourceRunStatus.SUCCESS },
      { id: 'r3', status: SourceRunStatus.PARTIAL },
      { id: 'r4', status: SourceRunStatus.FAILED },
    ]);
    prisma.adminAlert.findMany.mockResolvedValue([{ id: 'a1', severity: 'CRITICAL' }]);

    const service = new SourcesService(prisma as never);
    const summary = await service.getSourceHealthSummary();

    expect(summary.totalSources).toBe(4);
    expect(summary.activeSources).toBe(3);
    expect(summary.disabledSources).toBe(1);
    expect(summary.healthySources).toBe(1);
    expect(summary.degradedSources).toBe(1);
    expect(summary.failingSources).toBe(1);
    expect(summary.collectionSuccessRate).toBe(75);
    expect(summary.unresolvedAlerts).toHaveLength(1);
  });
});
