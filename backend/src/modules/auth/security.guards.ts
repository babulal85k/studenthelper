import {
  CanActivate,
  ExecutionContext,
  ForbiddenException,
  Injectable,
  UnauthorizedException,
} from '@nestjs/common';
import { FirebaseAdminService } from './firebase-admin.service';

interface SecurityRequest {
  method: string;
  path?: string;
  url?: string;
  headers: Record<string, string | undefined>;
}

const SAFE_HTTP_METHODS = new Set(['GET', 'HEAD', 'OPTIONS']);

/**
 * Enforces Origin/CSRF protection on state-changing browser requests.
 * Native mobile/server clients without an Origin header pass through and rely on Bearer auth + App Check.
 */
@Injectable()
export class OriginCsrfGuard implements CanActivate {
  canActivate(context: ExecutionContext): boolean {
    const req = context.switchToHttp().getRequest<SecurityRequest>();
    if (!req || SAFE_HTTP_METHODS.has((req.method ?? 'GET').toUpperCase())) {
      return true;
    }

    const origin = req.headers.origin ?? req.headers.Origin;
    if (!origin) {
      return true;
    }

    const allowedOrigins = (
      process.env.CORS_ALLOWED_ORIGINS ?? 'http://localhost:3000,http://localhost:3001'
    )
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);

    if (!allowedOrigins.includes(origin)) {
      throw new ForbiddenException(`Cross-origin state-changing request rejected for origin: ${origin}`);
    }
    return true;
  }
}

/**
 * Enforces Firebase App Check token validation when APP_CHECK_ENFORCED=true (staging/production).
 * Health probes remain exempt so Cloud Run liveness/readiness checks succeed.
 */
@Injectable()
export class AppCheckGuard implements CanActivate {
  constructor(private readonly firebaseAdmin: FirebaseAdminService) {}

  async canActivate(context: ExecutionContext): Promise<boolean> {
    if (process.env.APP_CHECK_ENFORCED !== 'true') {
      return true;
    }
    const req = context.switchToHttp().getRequest<SecurityRequest>();
    const url = req.path ?? req.url ?? '';
    if (url.endsWith('/health') || url.includes('/api/v1/health')) {
      return true;
    }

    const token =
      req.headers['x-firebase-appcheck'] ??
      req.headers['X-Firebase-AppCheck'];
    if (!token) {
      throw new UnauthorizedException('X-Firebase-AppCheck header is required.');
    }

    await this.firebaseAdmin.verifyAppCheckToken(token);
    return true;
  }
}
