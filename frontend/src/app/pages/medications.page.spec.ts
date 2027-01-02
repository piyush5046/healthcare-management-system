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
  let doseReviewed = false;
  let reconciliationReported = false;
  let reconciliationReviewed = false;
  let reconciliationStatus: 'TAKING' | 'STOPPED' | 'UNSURE' = 'STOPPED';
  let reconciliationDecision: 'CONFIRMED_CURRENT' | 'CONFIRMED_STOPPED' | 'FOLLOW_UP_REQUIRED' = 'FOLLOW_UP_REQUIRED';

  beforeEach(() => {
    requested = false;
    doseReported = false;
    doseReviewed = false;
    reconciliationReported = false;
    reconciliationReviewed = false;
    reconciliationStatus = 'STOPPED';
    reconciliationDecision = 'FOLLOW_UP_REQUIRED';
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
        reviewedAt: doseReviewed ? '2090-01-02T11:00:00Z' : null,
        reviewNote: doseReviewed ? 'Please contact the clinic if this continues.' : null,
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
        reviewedAt: doseReviewed ? '2090-01-02T11:00:00Z' : null,
        reviewNote: doseReviewed ? 'Please contact the clinic if this continues.' : null,
      }]);
      if (path === '/patient/medication-reconciliation-events' || path === '/doctor/medication-reconciliation') {
        return of(reconciliationReported ? [{
          id: 30, prescriptionId: 7, appointmentId: 12, patientId: 2,
          medication: 'Synthetic medication', dosage: 'Synthetic dosage',
          patientStatus: reconciliationStatus, patientNote: 'Patient-reported details',
          reportedAt: '2090-01-02T10:00:00Z',
          clinicianDecision: reconciliationReviewed ? reconciliationDecision : null,
          clinicianNote: reconciliationReviewed ? 'Please discuss this at your next visit.' : null,
          reviewedAt: reconciliationReviewed ? '2090-01-02T11:00:00Z' : null,
        }] : []);
      }
      return of([]);
    });
    api.post.mockImplementation((path: string, body?: { status?: string }) => {
      if (path.includes('/refill-requests')) requested = true;
      if (path.includes('/dose-events')) doseReported = true;
      if (path.includes('/reconciliation-events')) {
        reconciliationReported = true;
        if (body?.status === 'TAKING' || body?.status === 'STOPPED' || body?.status === 'UNSURE') {
          reconciliationStatus = body.status;
        }
      }
      return of({});
    });
    api.patch.mockImplementation((path: string, body?: { decision?: string }) => {
      if (path.includes('/medication-adherence/')) doseReviewed = true;
      if (path.includes('/medication-reconciliation/')) {
        reconciliationReviewed = true;
        if (body?.decision === 'CONFIRMED_CURRENT' || body?.decision === 'CONFIRMED_STOPPED' ||
            body?.decision === 'FOLLOW_UP_REQUIRED') {
          reconciliationDecision = body.decision;
        }
      }
      return of({});
    });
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

  it('filters unreviewed dose reports and sends a patient-visible review note', async () => {
    auth.account.set({ id: 3, email: 'doctor@example.test', role: 'DOCTOR' });
    const fixture = TestBed.createComponent(MedicationsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    expect(root.textContent).toContain('1 need review');
    const note = root.querySelector('textarea[placeholder="Write a brief follow-up note"]') as HTMLTextAreaElement;
    note.value = 'Please contact the clinic if this continues.';
    note.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    await fixture.whenStable();
    Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Mark reviewed & send note')?.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.patch).toHaveBeenCalledWith('/doctor/medication-adherence/20/review', {
      note: 'Please contact the clinic if this continues.',
    });
    expect(root.textContent).toContain('Dose report reviewed and follow-up sent to the patient.');
    expect(root.textContent).toContain('No reports need review');

    Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Reviewed')?.click();
    fixture.detectChanges();
    expect(root.textContent).toContain('Please contact the clinic if this continues.');
  });

  it('shows the clinician follow-up note in patient dose history', async () => {
    auth.account.set({ id: 2, email: 'patient@example.test', role: 'PATIENT' });
    doseReported = true;
    doseReviewed = true;
    const fixture = TestBed.createComponent(MedicationsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent)
      .toContain('Clinician follow-up: Please contact the clinic if this continues.');
  });

  it('lets a patient report a medication status and prevents duplicate pending reports', async () => {
    const fixture = TestBed.createComponent(MedicationsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Still taking')?.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/patient/prescriptions/7/reconciliation-events', {
      status: 'TAKING', note: '',
    });
    expect(root.textContent).toContain('You reported: Still taking');
    expect(root.textContent).toContain('Awaiting clinician review');
    expect(Array.from(root.querySelectorAll('button'))
      .some(button => button.textContent?.trim() === 'Stopped')).toBe(false);
  });

  it('lets the prescribing doctor review reconciliation and send a follow-up note', async () => {
    auth.account.set({ id: 3, email: 'doctor@example.test', role: 'DOCTOR' });
    reconciliationReported = true;
    const fixture = TestBed.createComponent(MedicationsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    const note = root.querySelector('textarea[placeholder="Optional confirmation note; required for follow-up"]') as HTMLTextAreaElement;
    note.value = 'Please discuss this at your next visit.';
    note.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    await fixture.whenStable();
    Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Needs follow-up')?.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.patch).toHaveBeenCalledWith('/doctor/medication-reconciliation/30', {
      decision: 'FOLLOW_UP_REQUIRED', note: 'Please discuss this at your next visit.',
    });
    expect(root.textContent).toContain('Medication status reviewed and the patient notified.');
    expect(root.textContent).toContain('No status reports need review');
    Array.from(root.querySelector('[aria-label="Filter medication status reports"]')?.querySelectorAll('button') ?? [])
      .find(button => button.textContent?.trim() === 'Reviewed')?.click();
    fixture.detectChanges();
    expect(root.textContent).toContain('Follow-up required');
  });
});
