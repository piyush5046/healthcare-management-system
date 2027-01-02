import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { AccountSecurityPage } from './account-security.page';

describe('doctor email verification', () => {
  const account = signal({ id: 1, email: 'doctor@example.test', role: 'DOCTOR', emailVerified: false });
  const auth = {
    account,
    reloadAccount: vi.fn(),
    requestEmailVerification: vi.fn(),
  };

  beforeEach(() => {
    account.set({ id: 1, email: 'doctor@example.test', role: 'DOCTOR', emailVerified: false });
    auth.reloadAccount.mockReset().mockResolvedValue(undefined);
    auth.requestEmailVerification.mockReset().mockResolvedValue(undefined);
    TestBed.configureTestingModule({
      imports: [AccountSecurityPage],
      providers: [
        { provide: AuthService, useValue: auth },
        { provide: Router, useValue: { navigate: vi.fn() } },
      ],
    });
  });

  it('allows a doctor to request verification and refresh the status', async () => {
    const fixture = TestBed.createComponent(AccountSecurityPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('Your account email has not been verified');
    Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Send verification email')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(auth.requestEmailVerification).toHaveBeenCalledWith('doctor@example.test');
    expect(root.textContent).toContain('verification instructions will be sent');
    auth.reloadAccount.mockImplementation(async () => account.update(current => ({ ...current, emailVerified: true })));
    Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Refresh verification status')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('Your account email is verified');
  });

  it('reports failure when verification status cannot be refreshed', async () => {
    auth.reloadAccount.mockRejectedValue(new Error('unavailable'));
    const fixture = TestBed.createComponent(AccountSecurityPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Something went wrong.');
  });
});
