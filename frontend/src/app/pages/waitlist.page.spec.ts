import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { WaitlistPage } from './waitlist.page';

describe('appointment waitlist page', () => {
  const api = { get: vi.fn(), post: vi.fn(), delete: vi.fn() };
  const slot = '2090-01-02T15:00:00Z';

  beforeEach(() => {
    api.get.mockReset();
    api.post.mockReset();
    api.delete.mockReset();
    api.get.mockImplementation((path: string) => path === '/doctors'
      ? of([{ id: 4, name: 'Waitlist Doctor', specialization: 'General', timezone: 'Asia/Kolkata' }])
      : path === '/waitlist' ? of([]) : of([slot]));
    TestBed.configureTestingModule({
      imports: [WaitlistPage],
      providers: [{ provide: ApiService, useValue: api }],
    });
  });

  it('lists occupied slots and joins without booking an appointment', async () => {
    const entry = {
      id: 7, doctorId: 4, doctorName: 'Waitlist Doctor', startsAt: slot,
      status: 'WAITING', createdAt: '2090-01-01T10:00:00Z', notifiedAt: null,
    };
    api.post.mockReturnValue(of(entry));
    const fixture = TestBed.createComponent(WaitlistPage);
    fixture.detectChanges();
    await fixture.componentInstance['load']();
    await fixture.whenStable();
    fixture.detectChanges();
    fixture.componentInstance['selectDoctor'](4);
    await fixture.componentInstance['loadSlots']();
    fixture.detectChanges();

    expect(api.get).toHaveBeenCalledWith(expect.stringContaining('/doctors/4/waitlist-slots?date='));
    expect(fixture.componentInstance['slots']()).toEqual([slot]);
    const root: HTMLElement = fixture.nativeElement;
    await fixture.componentInstance['join'](slot);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/waitlist', { doctorId: 4, startsAt: slot });
    expect(root.textContent).toContain('You joined the waitlist.');
    expect(root.textContent).toContain('Waiting for the slot to open');
  });
});
