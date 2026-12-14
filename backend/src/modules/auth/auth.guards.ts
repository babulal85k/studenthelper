import {
  CanActivate,
  createParamDecorator,
  ExecutionContext,
  ForbiddenException,
  Injectable,
  SetMetadata,
  UnauthorizedException,
} from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { PrismaService } from '../../prisma/prisma.service';
import { FirebaseAdminService, VerifiedFirebaseToken } from './firebase-admin.service';

export const REQUIRED_PERMISSIONS_KEY = 'examsaathi_required_permissions';

export const RequirePermissions = (...permissions: string[]) =>
  SetMetadata(REQUIRED_PERMISSIONS_KEY, permissions);

export interface AuthenticatedAdmin {
  id: string;
  firebaseUid: string;
  email: string;
  displayName: string;
  roleName: string;
  permissions: string[];
}

interface AuthenticatedRequest {
  headers: Record<string, string | undefined>;
  authUser?: VerifiedFirebaseToken;
  adminUser?: AuthenticatedAdmin;
}

@Injectable()
export class FirebaseAuthGuard implements CanActivate {
  constructor(private readonly firebaseAdmin: FirebaseAdminService) {}

  async canActivate(context: ExecutionContext): Promise<boolean> {
    const req = context.switchToHttp().getRequest<AuthenticatedRequest>();
    const authHeader = req.headers.authorization ?? req.headers.Authorization;
    if (!authHeader || !authHeader.startsWith('Bearer ')) {
      throw new UnauthorizedException('Authorization Bearer token is required.');
    }

    const token = authHeader.slice('Bearer '.length).trim();
    req.authUser = await this.firebaseAdmin.verifyIdToken(token);
    return true;
  }
}

@Injectable()
export class AdminRbacGuard implements CanActivate {
  constructor(
    private readonly reflector: Reflector,
    private readonly prisma: PrismaService,
  ) {}

  async canActivate(context: ExecutionContext): Promise<boolean> {
    const req = context.switchToHttp().getRequest<AuthenticatedRequest>();
    const authUser = req.authUser;
    if (!authUser) {
      throw new UnauthorizedException('Authentication required before authorization.');
    }

    const adminRecord = await this.prisma.adminUser.findUnique({
      where: { firebaseUid: authUser.uid },
      include: {
        role: {
          include: { permissions: true },
        },
      },
    });

    if (!adminRecord || !adminRecord.isActive) {
      throw new ForbiddenException('Active administrative account is required.');
    }

    const grantedPermissions = adminRecord.role.permissions.map((p) => p.permission);
    const adminContext: AuthenticatedAdmin = {
      id: adminRecord.id,
      firebaseUid: adminRecord.firebaseUid,
      email: adminRecord.email,
      displayName: adminRecord.displayName,
      roleName: adminRecord.role.name,
      permissions: grantedPermissions,
    };
    req.adminUser = adminContext;

    const requiredPermissions =
      this.reflector.getAllAndOverride<string[]>(REQUIRED_PERMISSIONS_KEY, [
        context.getHandler(),
        context.getClass(),
      ]) ?? [];

    if (
      requiredPermissions.length === 0 ||
      adminContext.roleName === 'SUPER_ADMIN' ||
      grantedPermissions.includes('*')
    ) {
      return true;
    }

    const missing = requiredPermissions.filter((perm) => !grantedPermissions.includes(perm));
    if (missing.length > 0) {
      throw new ForbiddenException(
        `Insufficient role permissions. Missing: ${missing.join(', ')}`,
      );
    }

    return true;
  }
}

export const CurrentAdmin = createParamDecorator(
  (_data: unknown, ctx: ExecutionContext): AuthenticatedAdmin => {
    const req = ctx.switchToHttp().getRequest<AuthenticatedRequest>();
    if (!req.adminUser) {
      throw new ForbiddenException('Admin context unavailable.');
    }
    return req.adminUser;
  },
);

export const CurrentAuthUser = createParamDecorator(
  (_data: unknown, ctx: ExecutionContext): VerifiedFirebaseToken => {
    const req = ctx.switchToHttp().getRequest<AuthenticatedRequest>();
    if (!req.authUser) {
      throw new UnauthorizedException('Authenticated user context unavailable.');
    }
    return req.authUser;
  },
);
