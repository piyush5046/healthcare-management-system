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
    specialistAppointmentId: null,
    scheduledAt: null,
    completedAt: null,
    outcomeSummary: null,
  };

  beforeEach(() => {
    api.get.mockReset();
    api.patch.mockReset();
    api.get.mockReturnValue(of([requested]));
    api.patch.mockImplementation((_path: string, body: {
      status: Referral['status']; scheduledAt?: string; outcomeSummary?: string;
    }) => of({
      ...requested,
      status: body.status,
      scheduledAt: body.scheduledAt ?? null,
      completedAt: body.status === 'COMPLETED' ? '2030-01-03T10:00:00Z' : null,
      outcomeSummary: body.outcomeSummary ?? null,
    }));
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
    api.get.mockReturnValue(of([{ ...requested, status: 'ACCEPTED' }]));
    const fixture = TestBed.createComponent(ReferralsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    expect(api.get).toHaveBeenCalledWith('/patient/referrals');
    expect(root.textContent).toContain('Demo Specialist');
    expect(root.textContent).toContain('Synthetic referral reason');
    expect(root.textContent).toContain('Accepted');
    const specialistLink = root.querySelector<HTMLAnchorElement>('a[href*="/doctors"]')!;
    expect(specialistLink.getAttribute('href')).toContain('doctorId=3');
    expect(specialistLink.getAttribute('href')).toContain('referralId=12');
  });

  it('lets the receiving doctor accept a referral and continue its workflow', async () => {
    auth.account.mockReturnValue({ id: 30, role: 'DOCTOR' });
    const fixture = TestBed.createComponent(ReferralsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(root.textContent).toContain('Patient #7');
    });

    expect(api.get).toHaveBeenCalledWith('/doctor/referral-queue');
    expect(api.get).toHaveBeenCalledWith('/doctor/referral-outbox');
    expect(root.textContent).toContain('Patient #7');
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Accept')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.patch).toHaveBeenCalledWith('/doctor/referrals/12/status', { status: 'ACCEPTED' });
    expect(root.textContent).toContain('Referral marked accepted.');
    expect(root.textContent).toContain('Mark scheduled');

    const scheduledAt = root.querySelector<HTMLInputElement>('input[type="datetime-local"]')!;
    scheduledAt.value = '2030-01-02T10:00';
    scheduledAt.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'Mark scheduled')?.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.patch).toHaveBeenLastCalledWith('/doctor/referrals/12/status', {
      status: 'SCHEDULED', scheduledAt: new Date('2030-01-02T10:00').toISOString(),
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(root.querySelector('textarea')).not.toBeNull();
    });

    const summary = root.querySelector<HTMLTextAreaElement>('textarea')!;
    summary.value = 'Synthetic specialist summary';
    summary.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'Complete and send outcome')?.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.patch).toHaveBeenLastCalledWith('/doctor/referrals/12/status', {
      status: 'COMPLETED', outcomeSummary: 'Synthetic specialist summary',
    });
    expect(root.textContent).toContain('Referral completed and outcome shared with the patient and referring doctor.');
  });

  it('shows completed referral outcomes in the referring doctor outbox', async () => {
    auth.account.mockReturnValue({ id: 2, role: 'DOCTOR' });
    const completed: Referral = {
      ...requested,
      status: 'COMPLETED',
      scheduledAt: '2030-01-02T10:00:00Z',
      completedAt: '2030-01-03T10:00:00Z',
      outcomeSummary: 'Synthetic specialist outcome summary',
    };
    api.get.mockImplementation((path: string) => path === '/doctor/referral-queue'
      ? of([]) : of([completed]));
    const fixture = TestBed.createComponent(ReferralsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(root.textContent).toContain('Closed-loop outcomes');
    });

    expect(root.textContent).toContain('Synthetic specialist outcome summary');
    expect(root.textContent).toContain('Completed');
  });
});
