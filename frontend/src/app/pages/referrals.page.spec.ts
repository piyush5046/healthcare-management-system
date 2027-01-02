import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Referral } from '../core/models';
import { ReferralsPage } from './referrals.page';

describe('referrals page', () => {
  const api = { get: vi.fn(), patch: vi.fn() };
  const auth = { account: vi.fn() };
  const requested: Referral = {
    id: 12,
    sourceAppointmentId: 4,
    patientId: 7,
    referringDoctorId: 2,
    referringDoctorName: 'Referring Doctor',
    receivingDoctorId: 3,
    receivingDoctorName: 'Demo Specialist',
    receivingSpecialization: 'Cardiology',
    reason: 'Synthetic referral reason',
    status: 'REQUESTED',
    createdAt: '2030-01-01T10:00:00Z',
    updatedAt: '2030-01-01T10:00:00Z',
  };

  beforeEach(() => {
    api.get.mockReset();
    api.patch.mockReset();
    api.get.mockReturnValue(of([requested]));
    api.patch.mockReturnValue(of({ ...requested, status: 'ACCEPTED' }));
    auth.account.mockReturnValue({ id: 7, role: 'PATIENT' });
    TestBed.configureTestingModule({
      imports: [ReferralsPage],
      providers: [
        provideRouter([]),
        { provide: ApiService, useValue: api },
        { provide: AuthService, useValue: auth },
      ],
    });
  });

  it('shows patient referral progress and links to the referred specialist', async () => {
    const fixture = TestBed.createComponent(ReferralsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    expect(api.get).toHaveBeenCalledWith('/patient/referrals');
    expect(root.textContent).toContain('Demo Specialist');
    expect(root.textContent).toContain('Synthetic referral reason');
    expect(root.textContent).toContain('Requested');
    const specialistLink = root.querySelector<HTMLAnchorElement>('a[href*="/doctors"]')!;
    expect(specialistLink.getAttribute('href')).toContain('doctorId=3');
  });

  it('lets the receiving doctor accept a referral and continue its workflow', async () => {
    auth.account.mockReturnValue({ id: 30, role: 'DOCTOR' });
    const fixture = TestBed.createComponent(ReferralsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    expect(api.get).toHaveBeenCalledWith('/doctor/referral-queue');
    expect(root.textContent).toContain('Patient #7');
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Accept')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.patch).toHaveBeenCalledWith('/doctor/referrals/12/status', { status: 'ACCEPTED' });
    expect(root.textContent).toContain('Referral marked accepted.');
    expect(root.textContent).toContain('Mark scheduled');
  });
});
