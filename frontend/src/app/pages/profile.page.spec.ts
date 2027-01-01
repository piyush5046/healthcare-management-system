import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { ProfilePage } from './profile.page';

describe('patient medical history', () => {
  const api = { get: vi.fn(), put: vi.fn() };

  beforeEach(() => {
    api.get.mockImplementation((path: string) => path === '/patients/me'
      ? of({ id: 1, name: 'Demo Patient', phone: null })
      : of({ allergies: 'Penicillin', conditions: 'Asthma' }));
    api.put.mockReturnValue(of({ allergies: 'Penicillin', conditions: 'Asthma' }));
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
});
