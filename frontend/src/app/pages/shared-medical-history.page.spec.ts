import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { SharedMedicalHistoryPage } from './shared-medical-history.page';

describe('shared medical histories for doctors', () => {
  const api = { get: vi.fn(), patch: vi.fn() };
  const allergyReport = {
    id: 21, patientId: 12, doctorId: 5, doctorName: 'Dr. Demo', reportType: 'CORRECTION',
    allergen: 'Latex', patientDetails: 'Please verify', allergiesAtReport: 'Latex',
    reportedAt: '2027-01-01T10:00:00Z', clinicianDecision: null, clinicianNote: null,
    clinicianConfirmedAllergies: null, reviewedAt: null,
  };

  beforeEach(() => {
    api.get.mockReset().mockImplementation((path: string) => path === '/doctors/me/patient-history-grants'
      ? of([{ patientId: 12, grantedAt: '2027-01-01T10:00:00Z', expiresAt: '2027-02-01T10:00:00Z' }])
      : path.endsWith('/allergy-reconciliation') ? of([allergyReport])
      : of({ allergies: 'Latex', conditions: 'Asthma' }));
    api.patch.mockReset().mockReturnValue(of({
      ...allergyReport, clinicianDecision: 'CONFIRMED', clinicianConfirmedAllergies: 'Latex, Asthma',
      reviewedAt: '2027-01-02T10:00:00Z',
    }));
    TestBed.configureTestingModule({
      imports: [SharedMedicalHistoryPage],
      providers: [provideRouter([]), { provide: ApiService, useValue: api }],
    });
  });

  it('lists active shares and fetches history only when the doctor opens a patient', async () => {
    const fixture = TestBed.createComponent(SharedMedicalHistoryPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.get).toHaveBeenCalledWith('/doctors/me/patient-history-grants');

    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('Patient #12');
    expect(root.querySelector('a[href="/doctor/patient-timeline/12"]')).not.toBeNull();
    expect(root.textContent).not.toContain('Latex');
    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'View history')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.get).toHaveBeenCalledWith('/doctors/me/patients/12/medical-history');
    expect(api.get).toHaveBeenCalledWith('/doctors/me/patients/12/allergy-reconciliation');
    expect(root.textContent).toContain('Latex');
    expect(root.textContent).toContain('Asthma');
    expect(root.textContent).toContain('Please verify');
  });

  it('saves the allergy list only after explicit clinician confirmation', async () => {
    const fixture = TestBed.createComponent(SharedMedicalHistoryPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'View history')?.click();
    await fixture.whenStable();
    fixture.detectChanges();
    const updatedAllergies = root.querySelector<HTMLTextAreaElement>('textarea[name="confirmedAllergies"]')!;
    updatedAllergies.value = 'Latex, Asthma';
    updatedAllergies.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'Confirm and save list')?.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.patch).toHaveBeenCalledWith('/doctors/me/allergy-reconciliation/21', {
      decision: 'CONFIRMED', note: '', expectedAllergies: 'Latex', updatedAllergies: 'Latex, Asthma',
    });
    expect(root.textContent).toContain('Allergy report reviewed and the patient notified.');
    expect(root.textContent).toContain('Confirmed allergy list: Latex, Asthma');
  });
});
