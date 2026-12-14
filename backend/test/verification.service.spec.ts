import { BadRequestException } from '@nestjs/common';
import { VerificationState } from '@prisma/client';
import { AuditService } from '../src/modules/audit/audit.module';
import { TypesenseSearchService } from '../src/modules/search/search.module';
import { VerificationService } from '../src/modules/verification/verification.module';
import { PrismaService } from '../src/prisma/prisma.service';

describe('VerificationService', () => {
  const mockAudit = { record: jest.fn().mockResolvedValue({}) } as unknown as AuditService;
  const mockSearch = {
    upsertRecruitment: jest.fn().mockResolvedValue(undefined),
    removeRecruitment: jest.fn().mockResolvedValue(undefined),
  } as unknown as TypesenseSearchService;

  const mockTx = {
    recruitment: { update: jest.fn().mockResolvedValue({ id: 'r1', verificationState: VerificationState.VERIFIED }) },
    verificationLog: { create: jest.fn().mockResolvedValue({}) },
    recruitmentUpdate: { create: jest.fn().mockResolvedValue({}) },
    contentRevision: { create: jest.fn().mockResolvedValue({}) },
  };

  const mockPrisma = {
    recruitment: { findUnique: jest.fn() },
    $transaction: jest.fn((cb: (tx: typeof mockTx) => unknown) => cb(mockTx)),
  } as unknown as PrismaService;

  beforeEach(() => {
    jest.clearAllMocks();
  });

  it('rejects skipping verification workflow (DRAFT -> PUBLISHED)', async () => {
    (mockPrisma.recruitment.findUnique as jest.Mock).mockResolvedValue({
      id: 'r1',
      verificationState: VerificationState.DRAFT,
      revisionNumber: 1,
      authority: { code: 'SSC', name: 'SSC' },
      category: { slug: 'SSC' },
      states: [],
      vacancyTotals: [],
      dates: [],
      qualificationRules: [],
    });

    const service = new VerificationService(mockPrisma, mockAudit, mockSearch);

    await expect(
      service.transitionRecruitment('r1', {
        targetState: VerificationState.PUBLISHED,
        actorAdminId: 'admin-1',
      }),
    ).rejects.toThrow(BadRequestException);
  });

  it('transitions PENDING_REVIEW -> VERIFIED inside transaction and writes audit + Typesense', async () => {
    (mockPrisma.recruitment.findUnique as jest.Mock).mockResolvedValue({
      id: 'r1',
      title: 'SSC CGL',
      referenceNumber: 'SSC-2026-01',
      verificationState: VerificationState.PENDING_REVIEW,
      revisionNumber: 1,
      authority: { code: 'SSC', name: 'Staff Selection Commission' },
      category: { slug: 'SSC' },
      states: [{ stateCode: 'IN' }],
      vacancyTotals: [{ totalCount: 500 }],
      dates: [],
      qualificationRules: [{ requiredLevel: 'Graduate' }],
    });

    const service = new VerificationService(mockPrisma, mockAudit, mockSearch);

    await service.transitionRecruitment('r1', {
      targetState: VerificationState.VERIFIED,
      actorAdminId: 'admin-1',
      comment: 'Verified against official SSC PDF',
    });

    expect(mockTx.verificationLog.create).toHaveBeenCalledTimes(1);
    expect(mockTx.contentRevision.create).toHaveBeenCalledTimes(1);
    expect(mockAudit.record).toHaveBeenCalledTimes(1);
    expect(mockSearch.upsertRecruitment).toHaveBeenCalledTimes(1);
  });
});
