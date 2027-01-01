import { signal } from '@angular/core';
import { convertToParamMap, ActivatedRoute, Router } from '@angular/router';
import { TestBed } from '@angular/core/testing';
import { AuthService } from '../core/auth.service';
import { AuthPage } from './auth.page';

describe('authentication entry points', () => {
  let query: Record<string, string>;
  const auth = {
    account: signal<{ id: number; email: string; role: string } | null>(null),
    login: vi.fn(),
    register: vi.fn(),
    requestPasswordReset: vi.fn(),
    resetPassword: vi.fn(),
    requestEmailVerification: vi.fn(),
    verifyEmail: vi.fn(),
  };
  const router = { navigateByUrl: vi.fn(), navigate: vi.fn() };

  beforeEach(() => {
    query = {};
    auth.account.set(null);
    router.navigateByUrl.mockResolvedValue(true);
    router.navigate.mockResolvedValue(true);
    TestBed.configureTestingModule({
      imports: [AuthPage],
      providers: [
        { provide: AuthService, useValue: auth },
        { provide: Router, useValue: router },
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(query) } } },
      ],
    });
  });

  it('opens the reset form from a link even when the user has an active session', () => {
    query['passwordResetToken'] = 'single-use-token';
    auth.account.set({ id: 1, email: 'demo@example.test', role: 'PATIENT' });
    TestBed.overrideProvider(ActivatedRoute, {
      useValue: { snapshot: { queryParamMap: convertToParamMap(query) } },
    });
    const fixture = TestBed.createComponent(AuthPage);
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Choose a new password');
    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });

  it('offers the generic recovery request screen from sign in', () => {
    const fixture = TestBed.createComponent(AuthPage);
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const forgot = Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.includes('Forgot password'));
    forgot?.click();
    fixture.detectChanges();

    expect(root.textContent).toContain('Enter your email and we’ll send reset instructions if an account exists.');
    expect(root.querySelector('input[type="email"]')).not.toBeNull();
  });

  it('verifies an email from a single-use link', async () => {
    query['emailVerificationToken'] = 'single-use-token';
    auth.verifyEmail.mockResolvedValue(undefined);
    TestBed.overrideProvider(ActivatedRoute, {
      useValue: { snapshot: { queryParamMap: convertToParamMap(query) } },
    });
    const fixture = TestBed.createComponent(AuthPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(auth.verifyEmail).toHaveBeenCalledWith('single-use-token');
    expect(router.navigate).toHaveBeenCalledWith(
      ['/login'],
      { replaceUrl: true, queryParams: { emailVerified: '1' } },
    );
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Email verified. You can sign in now.');
  });
});
