import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { AuthService } from './auth.service';
import { authGuard } from './auth.guard';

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
});
