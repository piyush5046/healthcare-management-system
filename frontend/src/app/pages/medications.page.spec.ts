import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { MedicationsPage } from './medications.page';

describe('medications page', () => {
  const api = { get: vi.fn(), post: vi.fn(), patch: vi.fn() };
  const auth = { account: signal({ id: 2, email: 'patient@example.test', role: 'PATIENT' }) };
  const patientPrescription = {
    prescriptionId: 7,
    appointmentId: 12,
    doctorName: 'Dr. Demo',
    medication: 'Synthetic medication',
    dosage: 'Synthetic dosage',
    instructions: 'Synthetic instructions',
    canRequestRefill: true,
    refillRequests: [],
  };
  let requested = false;
  let doseReported = false;

  beforeEach(() => {
    requested = false;
    doseReported = false;
    api.get.mockReset();
    api.post.mockReset();
    api.patch.mockReset();
    auth.account.set({ id: 2, email: 'patient@example.test', role: 'PATIENT' });
    api.get.mockImplementation((path: string) => {
      if (path === '/patient/medications') {
        return of([{
          ...patientPrescription,
          canRequestRefill: !requested,
          refillRequests: requested ? [{
            id: 10, status: 'PENDING', patientNote: null, doctorNote: null,
            requestedAt: '2090-01-02T10:00:00Z', reviewedAt: null,
          }] : [],
        }]);
      }
      if (path === '/patient/medication-dose-events') return of(doseReported ? [{
        id: 20, prescriptionId: 7, appointmentId: 12, patientId: 2,
        medication: 'Synthetic medication', dosage: 'Synthetic dosage',
        loggedAt: '2090-01-02T10:00:00Z', status: 'TAKEN',
      }] : []);
      if (path === '/doctor/refill-requests') return of([{
        id: 10, prescriptionId: 7, appointmentId: 12, patientId: 5,
        medication: 'Synthetic medication', dosage: 'Synthetic dosage',
        instructions: 'Synthetic instructions', patientNote: 'Please review',
        requestedAt: '2090-01-02T10:00:00Z',
      }]);
      if (path === '/doctor/medication-adherence') return of([{
        id: 20, prescriptionId: 7, appointmentId: 12, patientId: 2,
        medication: 'Synthetic medication', dosage: 'Synthetic dosage',
        loggedAt: '2090-01-02T10:00:00Z', status: 'MISSED',
      }]);
      return of([]);
    });
    api.post.mockImplementation((path: string) => {
      if (path.includes('/refill-requests')) requested = true;
      if (path.includes('/dose-events')) doseReported = true;
      return of({});
    });
    api.patch.mockReturnValue(of({}));
    TestBed.configureTestingModule({
      imports: [MedicationsPage],
      providers: [
        { provide: ApiService, useValue: api },
        { provide: AuthService, useValue: auth },
        provideRouter([]),
      ],
    });
  });

  it('lets a patient request review and shows the pending request', async () => {
    const fixture = TestBed.createComponent(MedicationsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    expect(root.textContent).toContain('Synthetic medication');
    Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Request refill review')?.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/patient/prescriptions/7/refill-requests', {});
    expect(root.textContent).toContain('Pending review');
    expect(root.textContent).toContain('Dose entries are self-reported');
  });

  it('lets a patient report a dose and shows the updated self-reported history', async () => {
    const fixture = TestBed.createComponent(MedicationsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Log dose taken')?.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/patient/prescriptions/7/dose-events', { status: 'TAKEN' });
    expect(root.textContent).toContain('Dose marked taken');
    expect(root.textContent).toContain('Synthetic medication · Taken');
    expect(root.textContent).toContain('do not provide reminders');
  });

  it('lets the assigned doctor approve a pending request', async () => {
    auth.account.set({ id: 3, email: 'doctor@example.test', role: 'DOCTOR' });
    const fixture = TestBed.createComponent(MedicationsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    expect(root.textContent).toContain('Please review');
    Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Approve request')?.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.patch).toHaveBeenCalledWith('/doctor/refill-requests/10', {
      status: 'APPROVED', note: '',
    });
    expect(root.textContent).toContain('Refill request approved.');
    expect(root.textContent).toContain('Synthetic medication');
    expect(root.textContent).toContain('Missed');
  });
});
