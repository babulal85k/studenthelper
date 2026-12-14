import {
  CallHandler,
  ExecutionContext,
  Injectable,
  Logger,
  NestInterceptor,
} from '@nestjs/common';
import { randomUUID } from 'crypto';
import { Observable, tap } from 'rxjs';

@Injectable()
export class RequestTracingInterceptor implements NestInterceptor {
  private readonly logger = new Logger('HTTP');

  intercept(context: ExecutionContext, next: CallHandler): Observable<unknown> {
    const http = context.switchToHttp();
    const request = http.getRequest<{ method: string; url: string; headers: Record<string, string | undefined> }>();
    const response = http.getResponse<{ setHeader: (k: string, v: string) => void; statusCode: number }>();

    const requestId = request.headers['x-request-id'] || randomUUID();
    response.setHeader('x-request-id', requestId);
    const start = Date.now();

    return next.handle().pipe(
      tap({
        next: () => {
          this.logger.log(
            JSON.stringify({
              requestId,
              method: request.method,
              path: request.url,
              statusCode: response.statusCode,
              durationMs: Date.now() - start,
            }),
          );
        },
        error: (err: unknown) => {
          this.logger.warn(
            JSON.stringify({
              requestId,
              method: request.method,
              path: request.url,
              durationMs: Date.now() - start,
              error: err instanceof Error ? err.message : 'Unknown error',
            }),
          );
        },
      }),
    );
  }
}
