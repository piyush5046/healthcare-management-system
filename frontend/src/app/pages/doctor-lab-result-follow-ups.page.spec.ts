import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { DoctorLabResultFollowUpsPage } from './doctor-lab-result-follow-ups.page';

describe('doctor lab result follow-ups', () => {
  const api = { get: vi.fn(), put: vi.fn() };
  const request = {
    id: 12,
    appointmentId: 3,
    labOrderId: 4,
    patientId: 5,
    testName: 'Synthetic panel',
    result: 'Synthetic result',
    resultedAt: '2030-01-01T10:00:00Z',
    patientMessage: 'Please clarify this result.',
    requestedAt: '2030-01-01T11:00:00Z',
  };

  beforeEach(() => {
    api.get.mockReset();
    api.put.mockReset();
    api.get.mockReturnValue(of([request]));
    api.put.mockReturnValue(of({ status: 'RESPONDED' }));
    TestBed.configureTestingModule({
      imports: [DoctorLabResultFollowUpsPage],
      providers: [provideRouter([]), { provide: ApiService, useValue: api }],
    });
  });

  it('loads the assigned doctor queue and removes a request after responding', async () => {
    const fixture = TestBed.createComponent(DoctorLabResultFollowUpsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('Please clarify this result.');
    expect(root.textContent).toContain('Synthetic result');
    expect(api.get).toHaveBeenCalledWith('/doctor/lab-result-follow-up-queue');

    const response = root.querySelector<HTMLTextAreaElement>('textarea[placeholder="Write a response for the patient"]')!;
    response.value = 'Please discuss this synthetic result at your visit.';
    response.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    response.dispatchEvent(new Event('change', { bubbles: true }));
    fixture.detectChanges();
    root.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.put).toHaveBeenCalledWith('/doctor/lab-result-follow-up-requests/12/respond', {
      response: 'Please discuss this synthetic result at your visit.',
    });
    expect(root.textContent).toContain('Response sent to the patient.');
    expect(root.textContent).not.toContain('Please clarify this result.');
  });
});
