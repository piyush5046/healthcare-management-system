import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AvailabilityPage } from './availability.page';

describe('weekly availability editor', () => {
  const api = { get: vi.fn(), put: vi.fn(), post: vi.fn(), delete: vi.fn() };

  beforeEach(() => {
    api.get.mockReset();
    api.put.mockReset();
    api.post.mockReset();
    api.delete.mockReset();
    TestBed.configureTestingModule({
      imports: [AvailabilityPage],
      providers: [{ provide: ApiService, useValue: api }],
    });
  });

  it('prevents saving an empty schedule when loading failed', async () => {
    api.get.mockImplementation((path: string) => path.endsWith('availability')
      ? throwError(() => new Error('offline')) : of([]));
    const fixture = TestBed.createComponent(AvailabilityPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('Retry loading availability');
    expect(root.querySelector<HTMLButtonElement>('.card-header button')!.disabled).toBe(true);
    expect(root.textContent).not.toContain('Save availability');
    expect(api.put).not.toHaveBeenCalled();
  });

  it('rejects overlapping hours without submitting', async () => {
    api.get.mockImplementation((path: string) => path.endsWith('availability') ? of({ timezone: 'UTC', windows: [
      { day: 'MONDAY', startMinute: 540, endMinute: 720 },
      { day: 'MONDAY', startMinute: 690, endMinute: 780 },
    ] }) : of([]));
    const fixture = TestBed.createComponent(AvailabilityPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.includes('Save availability'))!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('must not overlap');
    expect(api.put).not.toHaveBeenCalled();
  });

  it('saves the selected clinic time zone with the weekly hours', async () => {
    const schedule = { timezone: 'Asia/Kathmandu', windows: [{ day: 'MONDAY', startMinute: 540, endMinute: 600 }] };
    api.get.mockImplementation((path: string) => path.endsWith('availability') ? of(schedule) : of([]));
    api.put.mockReturnValue(of({ ...schedule, timezone: 'America/New_York' }));
    const fixture = TestBed.createComponent(AvailabilityPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const timezone = root.querySelector<HTMLSelectElement>('select[name="timezone"]')!;
    expect(Array.from(timezone.options).some(option => option.value === 'Asia/Kathmandu')).toBe(true);
    timezone.value = 'America/New_York';
    timezone.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.includes('Save availability'))!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.put).toHaveBeenCalledWith('/doctors/me/availability', {
      timezone: 'America/New_York', windows: schedule.windows,
    });
    expect(root.textContent).toContain('From (America/New_York)');
    expect(root.textContent).toContain('Availability saved.');
  });

  it('adds and removes a full-day time off block', async () => {
    api.get.mockImplementation((path: string) => path.endsWith('availability') ? of({ timezone: 'UTC', windows: [] }) : of([]));
    api.post.mockImplementation((path: string) => path.endsWith('/preview')
      ? of([{ id: 4, patientId: 3, startsAt: '2090-01-02T09:00:00Z', status: 'SCHEDULED' }])
      : of({ id: 7, date: '2090-01-02', startMinute: 0, endMinute: 1440 }));
    api.delete.mockReturnValue(of(null));
    const fixture = TestBed.createComponent(AvailabilityPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    const root: HTMLElement = fixture.nativeElement;
    const input = root.querySelector<HTMLInputElement>('input[name="blockedDate"]')!;
    input.value = '2090-01-02';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.post).toHaveBeenCalledWith('/doctors/me/time-off/preview', {
      date: '2090-01-02', startMinute: 0, endMinute: 1440,
    });
    expect(root.textContent).toContain('Appointment #4');
    expect(api.post).toHaveBeenCalledTimes(1);
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.includes('Confirm time off'))!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.post).toHaveBeenCalledWith('/doctors/me/time-off', {
      block: { date: '2090-01-02', startMinute: 0, endMinute: 1440 },
      acknowledged: [{ id: 4, startsAt: '2090-01-02T09:00:00Z', status: 'SCHEDULED' }],
    });
    expect(root.textContent).toContain('2090-01-02 · 00:00–24:00 UTC');
    root.querySelector<HTMLButtonElement>('[aria-label^="Remove time off"]')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.delete).toHaveBeenCalledWith('/doctors/me/time-off/7');
    expect(root.textContent).toContain('No time off added.');
  });

  it('requires a new review after the conflict set changes', async () => {
    api.get.mockImplementation((path: string) => path.endsWith('availability') ? of({ timezone: 'UTC', windows: [] }) : of([]));
    api.post.mockImplementation((path: string) => path.endsWith('/preview')
      ? of([]) : throwError(() => new HttpErrorResponse({ status: 409 })));
    const fixture = TestBed.createComponent(AvailabilityPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    const root: HTMLElement = fixture.nativeElement;
    const input = root.querySelector<HTMLInputElement>('input[name="blockedDate"]')!;
    input.value = '2090-01-02';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('No upcoming scheduled or confirmed appointments are affected.');
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.includes('Confirm time off'))!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('The affected appointments changed. Review time off again');
    expect(root.textContent).not.toContain('Confirm time off');
  });

  it('discards the review when the requested date changes', async () => {
    api.get.mockImplementation((path: string) => path.endsWith('availability') ? of({ timezone: 'UTC', windows: [] }) : of([]));
    api.post.mockReturnValue(of([]));
    const fixture = TestBed.createComponent(AvailabilityPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    const root: HTMLElement = fixture.nativeElement;
    const input = root.querySelector<HTMLInputElement>('input[name="blockedDate"]')!;
    input.value = '2090-01-02';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('Confirm time off');
    input.value = '2090-01-03';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(root.textContent).not.toContain('Confirm time off');
    expect(api.post).toHaveBeenCalledTimes(1);
  });

  it('offers retry instead of an empty list when time off cannot load', async () => {
    api.get.mockImplementation((path: string) => path.endsWith('availability')
      ? of({ timezone: 'UTC', windows: [] }) : throwError(() => new Error('offline')));
    const fixture = TestBed.createComponent(AvailabilityPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('Retry loading time off');
    expect(root.textContent).not.toContain('No time off added.');
    expect(root.querySelector('input[name="blockedDate"]')).toBeNull();
  });
});
