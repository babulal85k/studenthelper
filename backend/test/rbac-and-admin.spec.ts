import {
  BadRequestException,
  ExecutionContext,
  ForbiddenException,
  UnauthorizedException,
} from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { VerificationState } from '@prisma/client';
import { AdminService } from '../src/modules/admin/admin.module';
import { AuditService } from '../src/modules/audit/audit.module';
import {
  AdminRbacGuard,
  AuthenticatedAdmin,
  FirebaseAuthGuard,
} from '../src/modules/auth/auth.guards';
import { FirebaseAdminService } from '../src/modules/auth/firebase-admin.service';
import { PrismaService } from '../src/prisma/prisma.service';

function makeContext(req: Record<string, unknown>): ExecutionContext {
  return {
    switchToHttp: () => ({ getRequest: () => req }),
    getHandler: () => ({}),
    getClass: () => ({}),
  } as unknown as ExecutionContext;
}

describe('RBAC Guards & Admin CMS Policy Enforcement', () => {
  it('FirebaseAuthGuard fails closed when Authorization Bearer header is absent', async () => {
    const firebaseAdmin = { verifyIdToken: jest.fn() } as unknown as FirebaseAdminService;
    const guard = new FirebaseAuthGuard(firebaseAdmin);

    await expect(guard.canActivate(makeContext({ headers: {} }))).rejects.toThrow(
      UnauthorizedException,
    );
  });

  it('AdminRbacGuard blocks NEWS_EDITOR from recruitment:verify and allows VERIFICATION_OFFICER', async () => {
    const reflector = {
      getAllAndOverride: jest.fn().mockReturnValue(['recruitment:verify']),
    } as unknown as Reflector;

    const mockPrisma = {
      adminUser: {
        findUnique: jest
          .fn()
          .mockResolvedValueOnce({
            id: 'a1',
            firebaseUid: 'uid-editor',
            email: 'editor@examsaathi.in',
            displayName: 'News Editor',
            isActive: true,
            role: { name: 'NEWS_EDITOR', permissions: [{ permission: 'news:write' }] },
          })
          .mockResolvedValueOnce({
            id: 'a2',
            firebaseUid: 'uid-verifier',
            email: 'verifier@examsaathi.in',
            displayName: 'Verification Officer',
            isActive: true,
            role: {
              name: 'VERIFICATION_OFFICER',
              permissions: [{ permission: 'recruitment:verify' }],
            },
          }),
      },
    } as unknown as PrismaService;

    const guard = new AdminRbacGuard(reflector, mockPrisma);

    await expect(
      guard.canActivate(makeContext({ authUser: { uid: 'uid-editor' } })),
    ).rejects.toThrow(ForbiddenException);

    const allowed = await guard.canActivate(makeContext({ authUser: { uid: 'uid-verifier' } }));
    expect(allowed).toBe(true);
  });

  it('AdminService creates recruitments strictly in DRAFT state and writes an audit log', async () => {
    const mockPrisma = {
      recruitmentAuthority: { findUnique: jest.fn().mockResolvedValue({ id: 'auth-1', code: 'SSC', stateCode: 'IN' }) },
      recruitmentCategory: { findUnique: jest.fn().mockResolvedValue({ id: 'cat-1', slug: 'SSC' }) },
      recruitment: {
        create: jest.fn().mockResolvedValue({
          id: 'rec-draft-1',
          referenceNumber: 'SSC-2026-09',
          verificationState: VerificationState.DRAFT,
        }),
      },
    } as unknown as PrismaService;
    const mockAudit = { record: jest.fn().mockResolvedValue({}) } as unknown as AuditService;

    const service = new AdminService(mockPrisma, mockAudit);
    const admin: AuthenticatedAdmin = {
      id: 'admin-1',
      firebaseUid: 'uid-1',
      email: 'mgr@examsaathi.in',
      displayName: 'Manager',
      roleName: 'RECRUITMENT_MANAGER',
      permissions: ['recruitment:write'],
    };

    const created = await service.createRecruitmentDraft(
      {
        authorityCode: 'SSC',
        categorySlug: 'SSC',
        referenceNumber: 'SSC-2026-09',
        title: 'SSC Selection Post Examination',
        stateCodes: ['IN'],
      },
      admin,
    );

    expect(created.verificationState).toBe(VerificationState.DRAFT);
    expect(mockAudit.record).toHaveBeenCalledWith(
      expect.objectContaining({
        adminId: 'admin-1',
        action: 'RECRUITMENT_DRAFT_CREATED',
        entityId: 'rec-draft-1',
      }),
    );
  });

  it('AdminService forbids enabling advertisements inside photo, scanner, PDF, or export flows', async () => {
    const mockPrisma = {} as unknown as PrismaService;
    const mockAudit = { record: jest.fn() } as unknown as AuditService;
    const service = new AdminService(mockPrisma, mockAudit);
    const superAdmin: AuthenticatedAdmin = {
      id: 'sa-1',
      firebaseUid: 'uid-sa',
      email: 'sa@examsaathi.in',
      displayName: 'Super Admin',
      roleName: 'SUPER_ADMIN',
      permissions: ['*'],
    };

    await expect(
      service.upsertAdSetting(
        'android_photo_editor_banner',
        { enabled: true, testMode: true, frequencyCapHr: 4 },
        superAdmin,
      ),
    ).rejects.toThrow(BadRequestException);

    await expect(
      service.upsertAdSetting(
        'android_pdf_export_interstitial',
        { enabled: true, testMode: true, frequencyCapHr: 4 },
        superAdmin,
      ),
    ).rejects.toThrow(BadRequestException);
  });
});
