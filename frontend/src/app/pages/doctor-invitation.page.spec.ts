import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { DoctorInvitationPage } from './doctor-invitation.page';

describe('doctor invitation activation', () => {
  const token = 'a'.repeat(43);
  const auth = { acceptDoctorInvitation: vi.fn() };

  beforeEach(() => {
    window.history.replaceState(null, '', `/doctor-invitation#token=${token}`);
    auth.acceptDoctorInvitation.mockReset().mockResolvedValue(undefined);
    TestBed.configureTestingModule({
      imports: [DoctorInvitationPage],
      providers: [provideRouter([]), { provide: AuthService, useValue: auth }],
    });
  });

  afterEach(() => window.history.replaceState(null, '', '/'));

  async function enterPasswords(root: HTMLElement): Promise<void> {
    for (const input of root.querySelectorAll<HTMLInputElement>('input[type="password"]')) {
      input.value = 'doctor-password-123';
      input.dispatchEvent(new Event('input'));
    }
  }

  it('removes the secret from the URL and activates with the chosen password', async () => {
    const fixture = TestBed.createComponent(DoctorInvitationPage);
    fixture.detectChanges();
    await fixture.whenStable();
    const root: HTMLElement = fixture.nativeElement;
    expect(window.location.href).not.toContain(token);
    await enterPasswords(root);
    fixture.detectChanges();
    root.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(auth.acceptDoctorInvitation).toHaveBeenCalledWith(token, 'doctor-password-123');
    expect(root.textContent).toContain('Account activated');
    expect(root.querySelector('input[type="password"]')).toBeNull();
  });

  it('reports an invalid or expired invitation without showing a success message', async () => {
    auth.acceptDoctorInvitation.mockRejectedValue(new HttpErrorResponse({ status: 400 }));
    const fixture = TestBed.createComponent(DoctorInvitationPage);
    fixture.detectChanges();
    await fixture.whenStable();
    const root: HTMLElement = fixture.nativeElement;
    await enterPasswords(root);
    fixture.detectChanges();
    root.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('invalid, expired or revoked');
    expect(root.textContent).not.toContain('Account activated');
  });

  it('rejects a missing invitation without submitting', () => {
    window.history.replaceState(null, '', '/doctor-invitation');
    const fixture = TestBed.createComponent(DoctorInvitationPage);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('missing or invalid');
    expect(auth.acceptDoctorInvitation).not.toHaveBeenCalled();
  });
});
