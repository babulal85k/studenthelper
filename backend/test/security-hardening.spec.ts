import { ExecutionContext, ForbiddenException, UnauthorizedException } from '@nestjs/common';
import { AppCheckGuard, OriginCsrfGuard } from '../src/modules/auth/security.guards';

function mockHttpContext(req: Record<string, unknown>): ExecutionContext {
  return {
    switchToHttp: () => ({
      getRequest: () => req,
    }),
  } as unknown as ExecutionContext;
}

describe('Security Hardening Guards (CSRF Origin & Firebase App Check)', () => {
  const originalEnv = { ...process.env };

  afterEach(() => {
    process.env = { ...originalEnv };
  });

  it('OriginCsrfGuard rejects untrusted cross-origin POST and allows configured origins & native clients', () => {
    process.env.CORS_ALLOWED_ORIGINS = 'https://examsaathi.in,https://admin.examsaathi.in';
    const guard = new OriginCsrfGuard();

    expect(
      guard.canActivate(mockHttpContext({ method: 'GET', headers: { origin: 'https://evil.example' } })),
    ).toBe(true);

    expect(
      guard.canActivate(mockHttpContext({ method: 'POST', headers: {} })),
    ).toBe(true);

    expect(
      guard.canActivate(
        mockHttpContext({ method: 'POST', headers: { origin: 'https://examsaathi.in' } }),
      ),
    ).toBe(true);

    expect(() =>
      guard.canActivate(
        mockHttpContext({ method: 'POST', headers: { origin: 'https://evil.example' } }),
      ),
    ).toThrow(ForbiddenException);
  });

  it('AppCheckGuard fails closed when enforced and validates X-Firebase-AppCheck header', async () => {
    const firebaseMock = {
      verifyAppCheckToken: jest.fn().mockResolvedValue({ appId: 'android-app-1' }),
    };
    const guard = new AppCheckGuard(firebaseMock as never);

    // Disabled by default in local dev
    delete process.env.APP_CHECK_ENFORCED;
    await expect(
      guard.canActivate(mockHttpContext({ method: 'GET', path: '/api/v1/recruitments', headers: {} })),
    ).resolves.toBe(true);

    // Enforced in staging/prod
    process.env.APP_CHECK_ENFORCED = 'true';

    // Health endpoint exempt for Cloud Run probes
    await expect(
      guard.canActivate(mockHttpContext({ method: 'GET', path: '/api/v1/health', headers: {} })),
    ).resolves.toBe(true);

    // Missing header rejected
    await expect(
      guard.canActivate(mockHttpContext({ method: 'GET', path: '/api/v1/recruitments', headers: {} })),
    ).rejects.toThrow(UnauthorizedException);

    // Valid token accepted
    await expect(
      guard.canActivate(
        mockHttpContext({
          method: 'GET',
          path: '/api/v1/recruitments',
          headers: { 'x-firebase-appcheck': 'valid-app-check-jwt' },
        }),
      ),
    ).resolves.toBe(true);
    expect(firebaseMock.verifyAppCheckToken).toHaveBeenCalledWith('valid-app-check-jwt');
  });
});
