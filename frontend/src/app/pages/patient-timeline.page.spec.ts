import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { afterEach } from 'vitest';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Account, PatientTimelineEntry } from '../core/models';
import { PatientTimelinePage } from './patient-timeline.page';

describe('patient health timeline page', () => {
  const api = { get: vi.fn(), post: vi.fn() };
  const auth = { account: signal<Account | null>({ id: 2, email: 'patient@example.test', role: 'PATIENT', emailVerified: true }) };
  let originalCreateObjectUrl: PropertyDescriptor | undefined;
  let originalRevokeObjectUrl: PropertyDescriptor | undefined;
  const entries: PatientTimelineEntry[] = [
    {
      id: 'LAB_RESULT-5', category: 'LAB_RESULT', occurredAt: '2025-02-10T12:00:00Z',
      appointmentId: 31, title: 'Lab result · Synthetic panel', detail: 'Synthetic result detail',
      status: 'UNREVIEWED', dueDate: null,
    },
    {
      id: 'VISIT_SUMMARY-4', category: 'VISIT_SUMMARY', occurredAt: '2025-01-10T12:00:00Z',
      appointmentId: 30, title: 'Visit summary', detail: 'Synthetic visit summary',
      status: 'SHARED', dueDate: null,
    },
  ];

  beforeEach(() => {
    originalCreateObjectUrl = Object.getOwnPropertyDescriptor(URL, 'createObjectURL');
    originalRevokeObjectUrl = Object.getOwnPropertyDescriptor(URL, 'revokeObjectURL');
    api.get.mockReset().mockReturnValue(of(entries));
    api.post.mockReset().mockReturnValue(of(entries));
    auth.account.set({ id: 2, email: 'patient@example.test', role: 'PATIENT', emailVerified: true });
    TestBed.configureTestingModule({
      imports: [PatientTimelinePage],
      providers: [
        provideRouter([]),
        { provide: ApiService, useValue: api },
        { provide: AuthService, useValue: auth },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ patientId: '8' }) } } },
      ],
    });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
    if (originalCreateObjectUrl) Object.defineProperty(URL, 'createObjectURL', originalCreateObjectUrl);
    else Reflect.deleteProperty(URL, 'createObjectURL');
    if (originalRevokeObjectUrl) Object.defineProperty(URL, 'revokeObjectURL', originalRevokeObjectUrl);
    else Reflect.deleteProperty(URL, 'revokeObjectURL');
  });

  it('loads the patient timeline, filters entries, and links to source visits', async () => {
    const fixture = TestBed.createComponent(PatientTimelinePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    expect(api.get).toHaveBeenCalledWith('/patient/timeline');
    expect(root.textContent).toContain('Synthetic result detail');
    expect(root.textContent).toContain('Synthetic visit summary');
    expect(root.querySelector('a[href*="appointmentId=31"]')).not.toBeNull();

    const category = root.querySelector<HTMLSelectElement>('select[name="timelineCategory"]')!;
    category.value = 'LAB_RESULT';
    category.dispatchEvent(new Event('change', { bubbles: true }));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('Synthetic result detail');
    expect(root.textContent).not.toContain('Synthetic visit summary');

    const fromDate = root.querySelector<HTMLInputElement>('input[name="timelineFrom"]')!;
    fromDate.value = '2025-03-01';
    fromDate.dispatchEvent(new Event('input', { bubbles: true }));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('No timeline entries found');
  });

  it('uses the shared-patient endpoint for a clinician', async () => {
    auth.account.set({ id: 3, email: 'doctor@example.test', role: 'DOCTOR', emailVerified: true });
    const fixture = TestBed.createComponent(PatientTimelinePage);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(api.get).toHaveBeenCalledWith('/patient/timeline/shared/8');
  });

  it('audits and downloads filtered CSV with spreadsheet formula guards', async () => {
    api.post.mockReturnValue(of([{ ...entries[0], title: '=2+2', detail: '@unsafe value' }]));
    let exportedBlob: Blob | null = null;
    const createObjectURL = vi.fn((blob: Blob) => {
      exportedBlob = blob;
      return 'blob:health-timeline';
    });
    const revokeObjectURL = vi.fn();
    Object.defineProperty(URL, 'createObjectURL', { configurable: true, value: createObjectURL });
    Object.defineProperty(URL, 'revokeObjectURL', { configurable: true, value: revokeObjectURL });
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});

    const fixture = TestBed.createComponent(PatientTimelinePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'Download CSV')!.click();
    await fixture.whenStable();

    expect(api.post).toHaveBeenCalledWith('/patient/timeline/export', { format: 'CSV' });
    expect(exportedBlob).not.toBeNull();
    const csv = await exportedBlob!.text();
    expect(csv).toContain('Patient health timeline export');
    expect(csv).toContain(`"'=2+2"`);
    expect(csv).toContain(`"'@unsafe value"`);
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:health-timeline');
  });

  it('downloads the audited FHIR R4 collection as JSON', async () => {
    api.post.mockReturnValue(of({
      resourceType: 'Bundle',
      id: 'bundle-id',
      type: 'collection',
      timestamp: '2025-02-10T12:00:00Z',
      entry: [],
    }));
    const exportedBlob: { value: Blob | null } = { value: null };
    const createObjectURL = vi.fn((blob: Blob) => {
      exportedBlob.value = blob;
      return 'blob:fhir-timeline';
    });
    const revokeObjectURL = vi.fn();
    Object.defineProperty(URL, 'createObjectURL', { configurable: true, value: createObjectURL });
    Object.defineProperty(URL, 'revokeObjectURL', { configurable: true, value: revokeObjectURL });
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});

    const fixture = TestBed.createComponent(PatientTimelinePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'Download all as FHIR R4')!.click();
    await fixture.whenStable();

    expect(api.post).toHaveBeenCalledWith('/patient/timeline/export/fhir', {});
    expect(exportedBlob.value).not.toBeNull();
    expect(exportedBlob.value!.type).toBe('application/fhir+json;charset=utf-8');
    expect(JSON.parse(await exportedBlob.value!.text()).resourceType).toBe('Bundle');
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:fhir-timeline');
  });

  it('audits before opening the print dialog and clears print mode afterward', async () => {
    const print = vi.fn();
    vi.stubGlobal('print', print);
    const fixture = TestBed.createComponent(PatientTimelinePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'Print / Save PDF')!.click();
    await fixture.whenStable();

    expect(api.post).toHaveBeenCalledWith('/patient/timeline/export', { format: 'PRINT' });
    expect(print).toHaveBeenCalledOnce();
    expect(document.body.classList.contains('printing-health-timeline')).toBe(true);
    window.dispatchEvent(new Event('afterprint'));
    expect(document.body.classList.contains('printing-health-timeline')).toBe(false);
  });
});
