import { NotFoundException } from '@nestjs/common';
import { VerificationState } from '@prisma/client';
import { RecruitmentService } from '../src/modules/recruitment/recruitment.module';
import { TypesenseSearchService } from '../src/modules/search/search.module';
import { PrismaService } from '../src/prisma/prisma.service';

describe('RecruitmentService', () => {
  const mockPrisma = {
    $transaction: jest.fn(),
    recruitment: {
      findMany: jest.fn(),
      count: jest.fn(),
      findFirst: jest.fn(),
    },
  } as unknown as PrismaService;

  const mockSearch = {
    searchIds: jest.fn().mockResolvedValue(null),
  } as unknown as TypesenseSearchService;

  beforeEach(() => {
    jest.clearAllMocks();
  });

  it('filters public queries strictly to VERIFIED and PUBLISHED non-deleted records', async () => {
    (mockPrisma.$transaction as jest.Mock).mockResolvedValue([[], 0]);
    const service = new RecruitmentService(mockPrisma, mockSearch);

    const res = await service.listPublic({ state: 'CG', page: 1, pageSize: 20 });

    expect(res).toEqual({ items: [], page: 1, pageSize: 20, totalCount: 0 });
    expect(mockPrisma.recruitment.findMany).toHaveBeenCalledWith(
      expect.objectContaining({
        where: expect.objectContaining({
          verificationState: {
            in: [VerificationState.VERIFIED, VerificationState.PUBLISHED],
          },
          deletedAt: null,
        }),
      }),
    );
  });

  it('throws NotFoundException when recruitment is not verified or missing', async () => {
    (mockPrisma.recruitment.findFirst as jest.Mock).mockResolvedValue(null);
    const service = new RecruitmentService(mockPrisma, mockSearch);

    await expect(service.findPublicById('draft-id')).rejects.toThrow(NotFoundException);
  });
});
