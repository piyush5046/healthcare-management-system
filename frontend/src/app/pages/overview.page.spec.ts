import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { OverviewPage } from './overview.page';

describe('overview page', () => {
  const api = { get: vi.fn() };
  const auth = { account: signal({ id: 99, email: 'admin@example.test', role: 'ADMIN' }) };
  const appointments = [
    { id: 1, patientId: 11, doctorId: 1, startsAt: '2090-01-02T09:00:00Z', status: 'SCHEDULED' },
    { id: 2, patientId: 12, doctorId: 1, startsAt: '2090-01-03T10:00:00Z', status: 'COMPLETED' },
    { id: 3, patientId: 13, doctorId: 2, startsAt: '2090-01-03T11:00:00Z', status: 'CANCELLED' },
    { id: 4, patientId: 14, doctorId: 2, startsAt: '2090-01-04T12:00:00Z', status: 'NO_SHOW' },
  ];

  beforeEach(() => {
    api.get.mockReset();
    auth.account.set({ id: 99, email: 'admin@example.test', role: 'ADMIN' });
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of(appointments);
      if (path === '/doctors') return of([
        { id: 1, name: 'Dr. Alex', specialization: 'General', timezone: 'UTC' },
        { id: 2, name: 'Dr. Sam', specialization: 'Cardiology', timezone: 'UTC' },
      ]);
      if (path === '/care-overview') return of({
        upcomingAppointments: [], recentResults: [], recentSummaries: [], openTasks: [], actionItems: [],
      });
      return of([]);
    });
    TestBed.configureTestingModule({
      imports: [OverviewPage],
      providers: [
        { provide: ApiService, useValue: api },
        { provide: AuthService, useValue: auth },
        provideRouter([]),
      ],
    });
  });
  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('shows admin appointment outcomes and doctor workload for a selected date range', async () => {
    const fixture = TestBed.createComponent(OverviewPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    expect(root.textContent).toContain('Operations overview');
    expect(Array.from(root.querySelectorAll('.admin-stat-grid .stat-card strong')).map(node => node.textContent?.trim()))
      .toEqual(['4', '1', '1', '1']);
    expect(Array.from(root.querySelectorAll('.workload-row')).map(row =>
      `${row.querySelector('strong')?.textContent?.trim()} ${row.querySelector('.workload-label span')?.textContent?.trim()}`))
      .toEqual(['Dr. Alex 2 appointments', 'Dr. Sam 2 appointments']);

    const from = root.querySelector<HTMLInputElement>('input[name="adminFromDate"]')!;
    const through = root.querySelector<HTMLInputElement>('input[name="adminThroughDate"]')!;
    from.value = '2090-01-03';
    from.dispatchEvent(new Event('input'));
    through.value = '2090-01-03';
    through.dispatchEvent(new Event('input'));
    fixture.detectChanges();

    expect(Array.from(root.querySelectorAll('.admin-stat-grid .stat-card strong')).map(node => node.textContent?.trim()))
      .toEqual(['2', '1', '1', '0']);
    expect(Array.from(root.querySelectorAll('.workload-row')).map(row =>
      `${row.querySelector('strong')?.textContent?.trim()} ${row.querySelector('.workload-label span')?.textContent?.trim()}`))
      .toEqual(['Dr. Alex 1 appointment', 'Dr. Sam 1 appointment']);
  });

  it('rejects a reversed date range and lets admins clear it', async () => {
    const fixture = TestBed.createComponent(OverviewPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const from = root.querySelector<HTMLInputElement>('input[name="adminFromDate"]')!;
    const through = root.querySelector<HTMLInputElement>('input[name="adminThroughDate"]')!;
    from.value = '2090-01-04';
    from.dispatchEvent(new Event('input'));
    through.value = '2090-01-03';
    through.dispatchEvent(new Event('input'));
    fixture.detectChanges();

    expect(root.textContent).toContain('The start date must be on or before the end date.');
    expect(Array.from(root.querySelectorAll('.admin-stat-grid .stat-card strong')).map(node => node.textContent?.trim()))
      .toEqual(['0', '0', '0', '0']);
    expect(Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Export CSV')?.disabled)
      .toBe(true);

    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Clear dates')!.click();
    fixture.detectChanges();
    expect(Array.from(root.querySelectorAll('.admin-stat-grid .stat-card strong')).map(node => node.textContent?.trim()))
      .toEqual(['4', '1', '1', '1']);
  });

  it('downloads the filtered summary as formula-safe CSV without patient details', async () => {
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of(appointments);
      if (path === '/doctors') return of([
        { id: 1, name: '=HYPERLINK("x","open")', specialization: 'General', timezone: 'UTC' },
        { id: 2, name: 'Dr. Sam', specialization: 'Cardiology', timezone: 'UTC' },
      ]);
      return of([]);
    });
    const fixture = TestBed.createComponent(OverviewPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const from = root.querySelector<HTMLInputElement>('input[name="adminFromDate"]')!;
    const through = root.querySelector<HTMLInputElement>('input[name="adminThroughDate"]')!;
    from.value = '2090-01-03';
    from.dispatchEvent(new Event('input'));
    through.value = '2090-01-03';
    through.dispatchEvent(new Event('input'));
    fixture.detectChanges();

    const createObjectURL = vi.fn((_blob: Blob) => 'blob:admin-report');
    const revokeObjectURL = vi.fn();
    vi.stubGlobal('URL', { createObjectURL, revokeObjectURL });
    let downloadName = '';
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      downloadName = this.download;
    });
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Export CSV')!.click();

    expect(downloadName).toBe('appointment-report-2090-01-03-2090-01-03.csv');
    expect(createObjectURL).toHaveBeenCalledOnce();
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:admin-report');
    const blob = createObjectURL.mock.calls[0][0];
    expect(blob.type).toBe('text/csv;charset=utf-8');
    const csv = await blob.text();
    expect(csv).toContain('"From date","2090-01-03"');
    expect(csv).toContain('"Total appointments","2"');
    expect(csv).toContain('"Completed","1"');
    expect(csv).toContain('"Cancelled","1"');
    expect(csv).toContain('"No-shows","0"');
    expect(csv).toContain('"\'=HYPERLINK(""x"",""open"")","1"');
    expect(csv).not.toContain('patientId');
    expect(csv).not.toContain('Patient #');
  });

  it('keeps the existing overview for non-admin users', async () => {
    auth.account.set({ id: 2, email: 'patient@example.test', role: 'PATIENT' });
    const fixture = TestBed.createComponent(OverviewPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    expect(root.textContent).toContain('Recent appointments');
    expect(root.textContent).not.toContain('Appointment outcomes');
    expect(root.querySelector('input[name="adminFromDate"]')).toBeNull();
  });

  it('shows the unified patient action plan with owners and workflow links', async () => {
    auth.account.set({ id: 7, email: 'patient@example.test', role: 'PATIENT' });
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of(appointments);
      if (path === '/doctors') return of([{ id: 1, name: 'Dr. Alex', specialization: 'General', timezone: 'UTC' }]);
      if (path === '/care-overview') return of({
        upcomingAppointments: [{
          id: 31, doctorId: 1, doctorName: 'Dr. Alex', startsAt: '2090-01-05T10:00:00Z', status: 'CONFIRMED',
        }],
        recentResults: [{
          id: 9, appointmentId: 30, testName: 'Synthetic panel',
          result: 'Synthetic result', resultedAt: '2090-01-04T10:00:00Z',
        }],
        recentSummaries: [{
          appointmentId: 30, summary: 'Synthetic visit summary',
          followUpInstructions: 'Synthetic instructions', followUpDate: null,
          updatedAt: '2090-01-03T10:00:00Z',
        }],
        openTasks: [{
          id: 11, appointmentId: 30, title: 'Review care plan', description: null,
          dueDate: '2090-01-06', status: 'OPEN', createdAt: '2090-01-02T10:00:00Z',
          updatedAt: '2090-01-02T10:00:00Z', completedAt: null,
        }],
        actionItems: [
          {
            id: 'FOLLOW_UP_TASK-11', category: 'FOLLOW_UP_TASK', sourceId: 11,
            appointmentId: 30, patientId: 7, title: 'Review care plan',
            detail: 'Synthetic task detail', dueDate: '2090-01-06',
            createdAt: '2090-01-02T10:00:00Z', state: 'ACTION_REQUIRED',
            owner: 'PATIENT', ownerName: 'You', overdue: false,
          },
          {
            id: 'MEDICATION_RECONCILIATION-12', category: 'MEDICATION_RECONCILIATION',
            sourceId: 12, appointmentId: 30, patientId: 7, title: 'Medication status · Demo medicine',
            detail: 'Clinician follow-up note', dueDate: null, createdAt: '2090-01-02T11:00:00Z',
            state: 'ACTION_REQUIRED', owner: 'PATIENT', ownerName: 'You', overdue: false,
          },
          {
            id: 'LAB_RESULT_QUESTION-13', category: 'LAB_RESULT_QUESTION', sourceId: 13,
            appointmentId: 30, patientId: 7, title: 'Lab result question · Synthetic panel',
            detail: 'Waiting for a response', dueDate: null, createdAt: '2090-01-02T12:00:00Z',
            state: 'WAITING_FOR_CLINICIAN', owner: 'CLINICIAN', ownerName: 'Dr. Alex', overdue: false,
          },
        ],
      });
      return of([]);
    });
    const fixture = TestBed.createComponent(OverviewPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    expect(root.textContent).toContain('Your care overview');
    expect(root.textContent).toContain('Dr. Alex');
    expect(root.textContent).toContain('Synthetic result');
    expect(root.textContent).toContain('Synthetic visit summary');
    expect(root.textContent).toContain('Review care plan');
    expect(root.textContent).toContain('Care action plan');
    expect(root.textContent).toContain('Clinician follow-up note');
    expect(root.textContent).toContain('Waiting for clinician');
    expect(root.textContent).toContain('Owner: Dr. Alex');
    expect(root.querySelector('a[href*="appointmentId=31"]')).not.toBeNull();
    expect(root.querySelector('a[href*="appointmentId=30"]')).not.toBeNull();
    expect(root.querySelector('a[href="/medications"]')).not.toBeNull();
  });

  it('shows clinicians a cross-workflow queue of items needing attention', async () => {
    auth.account.set({ id: 3, email: 'doctor@example.test', role: 'DOCTOR' });
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of(appointments);
      if (path === '/doctors') return of([]);
      if (path === '/doctor/care-action-plan') return of([
        {
          id: 'FOLLOW_UP_TASK-21', category: 'FOLLOW_UP_TASK', sourceId: 21,
          appointmentId: 41, patientId: 8, title: 'Review requested', detail: 'Patient requested help.',
          dueDate: '2090-01-06', state: 'ACTION_REQUIRED', owner: 'CLINICIAN',
          ownerName: 'You', overdue: false, createdAt: '2090-01-02T10:00:00Z',
        },
        {
          id: 'LAB_RESULT_QUESTION-22', category: 'LAB_RESULT_QUESTION', sourceId: 22,
          appointmentId: 42, patientId: 9, title: 'Lab result question · Synthetic panel',
          detail: 'Synthetic question', dueDate: null, state: 'ACTION_REQUIRED',
          owner: 'CLINICIAN', ownerName: 'You', overdue: true, createdAt: '2090-01-02T11:00:00Z',
        },
      ]);
      return of([]);
    });
    const fixture = TestBed.createComponent(OverviewPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    expect(root.textContent).toContain('Needs attention');
    expect(root.textContent).toContain('CARE ACTION QUEUE');
    expect(root.textContent).toContain('Review requested');
    expect(root.textContent).toContain('Lab result question · Synthetic panel');
    expect(root.textContent).toContain('Overdue');
    expect(root.querySelector('a[href*="appointmentId=41"]')).not.toBeNull();
    expect(root.querySelector('a[href*="appointmentId=41"]')?.textContent).toContain('Review');
    expect(root.querySelector('a[href="/doctor/lab-result-follow-ups"]')?.textContent).toContain('Respond to question');
  });
});
