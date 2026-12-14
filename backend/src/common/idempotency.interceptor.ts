import {
  CallHandler,
  ExecutionContext,
  Injectable,
  NestInterceptor,
} from '@nestjs/common';
import { Observable, of, tap } from 'rxjs';

interface CachedResponse {
  body: unknown;
  expiresAt: number;
}

/**
 * In-memory idempotency guard for mutation requests carrying an Idempotency-Key header.
 * Can be backed by Redis in multi-instance Cloud Run deployments.
 */
@Injectable()
export class IdempotencyInterceptor implements NestInterceptor {
  private readonly cache = new Map<string, CachedResponse>();
  private readonly ttlMs = 10 * 60 * 1000;

  intercept(context: ExecutionContext, next: CallHandler): Observable<unknown> {
    const req = context.switchToHttp().getRequest<{
      method: string;
      url: string;
      headers: Record<string, string | undefined>;
    }>();

    if (req.method === 'GET' || req.method === 'HEAD') {
      return next.handle();
    }

    const key = req.headers['idempotency-key'];
    if (!key) {
      return next.handle();
    }

    const compositeKey = `${req.method}:${req.url}:${key}`;
    const existing = this.cache.get(compositeKey);
    const now = Date.now();

    if (existing && existing.expiresAt > now) {
      return of(existing.body);
    }

    return next.handle().pipe(
      tap((body) => {
        this.cache.set(compositeKey, { body, expiresAt: now + this.ttlMs });
      }),
    );
  }
}
