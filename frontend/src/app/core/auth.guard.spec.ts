import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import {
  ActivatedRouteSnapshot,
  provideRouter,
  RedirectCommand,
  Router,
  RouterStateSnapshot,
} from '@angular/router';
import { AuthService } from './auth.service';
import { authGuard, fhirShareAuthGuard } from './auth.guard';

@Component({ standalone: true, template: '' })
class GuardTestPage {}

describe('authentication guard', () => {
  const auth = {
    account: signal<{ id: number; email: string; role: string } | null>(null),
    restoreSession: vi.fn(),
  };

  beforeEach(() => {
    auth.account.set(null);
    auth.restoreSession.mockReset();
    TestBed.configureTestingModule({
      imports: [GuardTestPage],
      providers: [
        provideRouter([
          { path: 'secure', component: GuardTestPage, canActivate: [authGuard] },
          { path: 'shared/fhir', component: GuardTestPage, canActivate: [fhirShareAuthGuard] },
          { path: 'login', component: GuardTestPage },
        ]),
        { provide: AuthService, useValue: auth },
      ],
    });
  });

  it('restores the cookie session before allowing protected navigation', async () => {
    auth.restoreSession.mockImplementation(async () => {
      auth.account.set({ id: 1, email: 'patient@example.test', role: 'PATIENT' });
      return true;
    });
    const router = TestBed.inject(Router);

    await expect(router.navigateByUrl('/secure')).resolves.toBe(true);

    expect(auth.restoreSession).toHaveBeenCalledOnce();
    expect(router.url).toBe('/secure');
  });

  it('redirects to login when there is no refresh session', async () => {
    auth.restoreSession.mockResolvedValue(false);
    const router = TestBed.inject(Router);

    await expect(router.navigateByUrl('/secure')).resolves.toBe(true);

    expect(router.url).toBe('/login');
  });

  it('carries the private share token through the login redirect without putting it in the URL', async () => {
    const shareToken = 'a'.repeat(43);
    auth.restoreSession.mockResolvedValue(false);
    const router = TestBed.inject(Router);
    window.location.hash = `#token=${shareToken}`;

    const redirect = await TestBed.runInInjectionContext(() =>
      fhirShareAuthGuard({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot),
    );

    expect(redirect).toBeInstanceOf(RedirectCommand);
    if (redirect instanceof RedirectCommand) {
      expect(router.serializeUrl(redirect.redirectTo)).toBe('/login');
      expect(router.serializeUrl(redirect.redirectTo)).not.toContain(shareToken);
      expect(redirect.navigationBehaviorOptions?.state).toEqual({ fhirShareToken: shareToken });
    }
    window.history.replaceState(null, '', '/');
  });
});
