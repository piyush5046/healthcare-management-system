import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { PreventiveCareItem } from '../core/models';
import { PreventiveCarePage } from './preventive-care.page';

describe('preventive care page', () => {
  const api = { get: vi.fn(), patch: vi.fn() };
  const dueItem: PreventiveCareItem = {
    id: 14,
    appointmentId: 38,
    patientId: 2,
    doctorName: 'Demo Doctor',
    category: 'SCREENING',
    title: 'Synthetic screening',
    dueDate: '2090-02-01',
    status: 'DUE',
    createdAt: '2090-01-02T10:00:00Z',
    updatedAt: '2090-01-02T10:00:00Z',
  };

  beforeEach(() => {
    api.get.mockReset().mockReturnValue(of([dueItem]));
    api.patch.mockReset().mockReturnValue(of({ ...dueItem, status: 'SCHEDULED' }));
    TestBed.configureTestingModule({
      imports: [PreventiveCarePage],
      providers: [provideRouter([]), { provide: ApiService, useValue: api }],
    });
  });

  it('tracks a patient update and shows the new status', async () => {
    const fixture = TestBed.createComponent(PreventiveCarePage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    expect(api.get).toHaveBeenCalledWith('/patient/preventive-care');
    expect(root.textContent).toContain('Synthetic screening');
    expect(root.textContent).toContain('Due');
    Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Mark scheduled')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.patch).toHaveBeenCalledWith('/patient/preventive-care/14/status', { status: 'SCHEDULED' });
    expect(root.textContent).toContain('Scheduled');
    expect(root.textContent).toContain('Your clinician has been notified.');
  });
});
