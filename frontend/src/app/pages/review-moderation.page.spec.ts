import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { ReviewModerationPage } from './review-moderation.page';

describe('review moderation page', () => {
  const api = { get: vi.fn(), patch: vi.fn() };
  const reviews = [
    { id: 8, appointmentId: 21, doctorName: 'Dr. Alex', rating: 2, comment: 'Needs review', createdAt: '2090-01-03T12:00:00Z', hidden: false },
    { id: 7, appointmentId: 20, doctorName: 'Dr. Sam', rating: 5, comment: null, createdAt: '2090-01-02T12:00:00Z', hidden: true },
  ];

  beforeEach(() => {
    api.get.mockReset().mockReturnValue(of(reviews));
    api.patch.mockReset().mockImplementation((_path: string, body: { hidden: boolean }) =>
      of({ ...reviews[0], hidden: body.hidden }));
    TestBed.configureTestingModule({
      imports: [ReviewModerationPage],
      providers: [{ provide: ApiService, useValue: api }],
    });
  });

  it('hides and restores reviews and updates the visibility filter', async () => {
    const fixture = TestBed.createComponent(ReviewModerationPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;

    expect(api.get).toHaveBeenCalledWith('/admin/reviews');
    expect(root.textContent).toContain('Dr. Alex');
    expect(root.textContent).not.toContain('Dr. Sam');
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Hide review')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.patch).toHaveBeenCalledWith('/admin/reviews/8/visibility', { hidden: true });
    expect(root.textContent).toContain('Review hidden from the doctor directory.');
    expect(root.textContent).not.toContain('Dr. Alex');

    const filter = root.querySelector<HTMLSelectElement>('select[name="reviewVisibility"]')!;
    filter.value = 'HIDDEN';
    filter.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(root.textContent).toContain('Dr. Alex');
    expect(root.textContent).toContain('Hidden');
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Restore review')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.patch).toHaveBeenLastCalledWith('/admin/reviews/8/visibility', { hidden: false });
    expect(root.textContent).toContain('Review restored to the doctor directory.');
    expect(root.textContent).not.toContain('Dr. Alex');
  });
});
