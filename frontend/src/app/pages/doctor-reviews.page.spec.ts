import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { DoctorReviewsPage } from './doctor-reviews.page';

describe('doctor review responses', () => {
  const api = { get: vi.fn(), put: vi.fn(), delete: vi.fn() };
  const review = {
    id: 7, rating: 5, comment: 'Helpful visit', createdAt: '2090-01-01T10:00:00Z',
    doctorResponse: null, doctorResponseAt: null, hidden: false,
  };

  beforeEach(() => {
    api.get.mockReset().mockReturnValue(of([review]));
    api.put.mockReset().mockImplementation((_path: string, body: { response: string }) =>
      of({ ...review, doctorResponse: body.response, doctorResponseAt: '2090-01-01T11:00:00Z' }));
    api.delete.mockReset().mockReturnValue(of(undefined));
    TestBed.configureTestingModule({
      imports: [DoctorReviewsPage],
      providers: [{ provide: ApiService, useValue: api }],
    });
  });

  it('loads a doctor’s reviews and publishes a trimmed response', async () => {
    const fixture = TestBed.createComponent(DoctorReviewsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const textarea = root.querySelector<HTMLTextAreaElement>('textarea')!;
    textarea.value = '  Thank you for sharing.  ';
    textarea.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    fixture.detectChanges();
    root.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.get).toHaveBeenCalledWith('/doctor/reviews');
    expect(api.put).toHaveBeenCalledWith('/doctor/reviews/7/response', { response: 'Thank you for sharing.' });
    expect(root.textContent).toContain('Your response is now public.');
  });

  it('deletes an existing response', async () => {
    api.get.mockReturnValue(of([{ ...review, doctorResponse: 'Thank you.', doctorResponseAt: '2090-01-01T11:00:00Z' }]));
    const fixture = TestBed.createComponent(DoctorReviewsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const root: HTMLElement = fixture.nativeElement;
    root.querySelector<HTMLButtonElement>('button.danger-text')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.delete).toHaveBeenCalledWith('/doctor/reviews/7/response');
    expect(root.textContent).toContain('Your response was removed.');
  });
});
