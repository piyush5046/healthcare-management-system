import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Account, PatientTimelineEntry } from '../core/models';
import { PatientTimelinePage } from './patient-timeline.page';

describe('patient health timeline page', () => {
  const api = { get: vi.fn() };
  const auth = { account: signal<Account | null>({ id: 2, email: 'patient@example.test', role: 'PATIENT' }) };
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
    api.get.mockReset().mockReturnValue(of(entries));
    auth.account.set({ id: 2, email: 'patient@example.test', role: 'PATIENT' });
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
    auth.account.set({ id: 3, email: 'doctor@example.test', role: 'DOCTOR' });
    const fixture = TestBed.createComponent(PatientTimelinePage);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(api.get).toHaveBeenCalledWith('/patient/timeline/shared/8');
  });
});
