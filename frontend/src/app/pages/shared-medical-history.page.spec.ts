import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { SharedMedicalHistoryPage } from './shared-medical-history.page';

describe('shared medical histories for doctors', () => {
  const api = { get: vi.fn() };

  beforeEach(() => {
    api.get.mockReset().mockImplementation((path: string) => path === '/doctors/me/patient-history-grants'
      ? of([{ patientId: 12, grantedAt: '2027-01-01T10:00:00Z', expiresAt: '2027-02-01T10:00:00Z' }])
      : of({ allergies: 'Latex', conditions: 'Asthma' }));
    TestBed.configureTestingModule({
      imports: [SharedMedicalHistoryPage],
      providers: [{ provide: ApiService, useValue: api }],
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
    expect(root.textContent).not.toContain('Latex');
    Array.from(root.querySelectorAll<HTMLButtonElement>('button'))
      .find(button => button.textContent?.trim() === 'View history')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.get).toHaveBeenLastCalledWith('/doctors/me/patients/12/medical-history');
    expect(root.textContent).toContain('Latex');
    expect(root.textContent).toContain('Asthma');
  });
});
