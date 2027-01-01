import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { ProfilePage } from './profile.page';

describe('patient medical history', () => {
  const api = { get: vi.fn(), put: vi.fn(), post: vi.fn(), delete: vi.fn() };
  const grant = {
    id: 9, doctorId: 5, doctorName: 'Dr. Demo', grantedAt: '2027-01-01T10:00:00Z',
    expiresAt: '2027-01-31T10:00:00Z', revokedAt: null, status: 'ACTIVE',
  };

  beforeEach(() => {
    api.get.mockReset().mockImplementation((path: string) => {
      if (path === '/patients/me') return of({ id: 1, name: 'Demo Patient', phone: null });
      if (path === '/patients/me/medical-history/access-grants') return of([]);
      if (path === '/doctors') return of([{ id: 5, name: 'Dr. Demo', specialization: 'General' }]);
      return of({ allergies: 'Penicillin', conditions: 'Asthma' });
    });
    api.put.mockReset().mockReturnValue(of({ allergies: 'Penicillin', conditions: 'Asthma' }));
    api.post.mockReset().mockReturnValue(of(grant));
    api.delete.mockReset().mockReturnValue(of(undefined));
    TestBed.configureTestingModule({
      imports: [ProfilePage],
      providers: [
        { provide: ApiService, useValue: api },
        { provide: AuthService, useValue: { account: signal({ id: 1, email: 'patient@example.com', role: 'PATIENT' }) } },
      ],
    });
  });

  it('loads the patient’s history and saves trimmed synthetic data', async () => {
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    expect(api.get).toHaveBeenCalledWith('/patients/me/medical-history');
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(root.querySelector<HTMLTextAreaElement>('textarea[name="allergies"]')).not.toBeNull();
    });
    expect(root.querySelector<HTMLTextAreaElement>('textarea[name="allergies"]')!.value).toBe('Penicillin');

    const allergies = root.querySelector<HTMLTextAreaElement>('textarea[name="allergies"]')!;
    allergies.value = '  Latex  ';
    allergies.dispatchEvent(new Event('input'));
    const conditions = root.querySelector<HTMLTextAreaElement>('textarea[name="conditions"]')!;
    conditions.value = '  Asthma  ';
    conditions.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    Array.from(root.querySelectorAll<HTMLFormElement>('form'))[1].dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.put).toHaveBeenCalledWith('/patients/me/medical-history', {
      allergies: 'Latex', conditions: 'Asthma',
    });
    expect(root.textContent).toContain('Medical history saved.');
  });

  it('grants a selected doctor time-limited access and supports revocation', async () => {
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const root: HTMLElement = fixture.nativeElement;
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(root.querySelector<HTMLSelectElement>('select[name="doctorId"]')).not.toBeNull();
    });
    const doctor = root.querySelector<HTMLSelectElement>('select[name="doctorId"]')!;
    doctor.selectedIndex = 1;
    doctor.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    root.querySelector<HTMLFormElement>('form.access-grant-form')!
      .dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/patients/me/medical-history/access-grants', {
      doctorId: 5, durationDays: 30,
    });
    expect(root.textContent).toContain('Access granted to Dr. Demo.');

    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'Revoke access')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.delete).toHaveBeenCalledWith('/patients/me/medical-history/access-grants/9');
    expect(root.textContent).toContain('Access to Dr. Demo was revoked.');
  });
});
