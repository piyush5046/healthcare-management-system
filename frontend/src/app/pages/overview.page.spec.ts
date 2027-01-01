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
});
