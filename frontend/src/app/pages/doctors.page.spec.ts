import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { of, Subject } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { DoctorsPage } from './doctors.page';

describe('available appointment slots', () => {
  const api = { get: vi.fn(), post: vi.fn() };
  const route = { snapshot: { queryParamMap: { get: vi.fn() } } };
  const doctors = [
    { id: 1, name: 'First Doctor', specialization: 'General', timezone: 'UTC' },
    { id: 2, name: 'Second Doctor', specialization: 'General', timezone: 'UTC' },
  ];

  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2090, 0, 2));
    route.snapshot.queryParamMap.get.mockReset().mockReturnValue(null);
    api.get.mockReset().mockImplementation((path: string) => path === '/doctors' ? of(doctors) : of(['2090-01-02T10:00:00Z']));
    api.post.mockReset().mockReturnValue(of({ id: 1 }));
    TestBed.configureTestingModule({
      imports: [DoctorsPage],
      providers: [
        { provide: ApiService, useValue: api },
        { provide: AuthService, useValue: { account: signal({ role: 'PATIENT' }) } },
        { provide: ActivatedRoute, useValue: route },
      ],
    });
  });
  afterEach(() => { vi.useRealTimers(); vi.unstubAllEnvs(); });

  it('books a late local slot from the following UTC day without changing its instant', async () => {
    vi.stubEnv('TZ', 'America/Los_Angeles');
    vi.setSystemTime(new Date(2090, 0, 2));
    const lateSlot = '2090-01-03T07:30:00Z';
    api.get.mockImplementation((path: string) => path === '/doctors'
      ? of([doctors[0]]) : of([lateSlot]));
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll<HTMLButtonElement>('.doctor-row button'))
      .find(button => button.textContent?.trim() === 'Book')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    const select = root.querySelector<HTMLSelectElement>('select[name="startsAt"]')!;
    expect(root.textContent).toContain('America/Los_Angeles');
    expect(select.textContent).toContain('23:30 GMT-8');
    expect(api.get).toHaveBeenCalledWith('/doctors/1/slots?date=2090-01-02');
    expect(api.get).toHaveBeenCalledWith('/doctors/1/slots?date=2090-01-03');
    select.value = lateSlot;
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(api.post).toHaveBeenCalledWith('/appointments', { doctorId: 1, startsAt: lateSlot });
  });

  it('preselects a referred specialist from the directory link', async () => {
    route.snapshot.queryParamMap.get.mockImplementation((key: string) => key === 'doctorId' ? '2' : null);
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.get).toHaveBeenCalledWith('/doctors/2/slots?date=2090-01-02');
  });

  it('books the selected specialist slot with the accepted referral id', async () => {
    route.snapshot.queryParamMap.get.mockImplementation((key: string) =>
      key === 'doctorId' ? '2' : key === 'referralId' ? '12' : null);
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const root: HTMLElement = fixture.nativeElement;
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(root.querySelector('select[name="startsAt"]')).not.toBeNull();
    });
    const select = root.querySelector<HTMLSelectElement>('select[name="startsAt"]')!;
    select.value = '2090-01-02T10:00:00Z';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/appointments', {
      doctorId: 2, startsAt: '2090-01-02T10:00:00Z', referralId: 12,
    });
    expect(root.textContent).toContain('Specialist visit booked and referral scheduled.');
  });

  it('books a displayed slot and refreshes the list', async () => {
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll<HTMLButtonElement>('.doctor-row button'))
      .find(button => button.textContent?.trim() === 'Book')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    const select = root.querySelector<HTMLSelectElement>('select[name="startsAt"]')!;
    select.value = '2090-01-02T10:00:00Z';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.post).toHaveBeenCalledWith('/appointments', { doctorId: 1, startsAt: '2090-01-02T10:00:00Z' });
    expect(root.textContent).toContain('Appointment booked.');
    const slotCalls = api.get.mock.calls.filter(([path]) => path.startsWith('/doctors/1/slots'));
    expect(slotCalls.length).toBeGreaterThanOrEqual(2);
    expect(slotCalls.length % 2).toBe(0);
  });

  it('does not display stale slots when the doctor changes', async () => {
    const first = new Subject<string[]>();
    const second = new Subject<string[]>();
    api.get.mockImplementation((path: string) => path === '/doctors' ? of(doctors) : path.startsWith('/doctors/1/') ? first : second);
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const buttons = Array.from(root.querySelectorAll<HTMLButtonElement>('.doctor-row button'))
      .filter(button => button.textContent?.trim() === 'Book');
    buttons[0].click();
    buttons[1].click();
    second.next(['2090-01-02T11:00:00Z']);
    second.complete();
    await fixture.whenStable();
    first.next(['2090-01-02T10:00:00Z']);
    first.complete();
    await fixture.whenStable();
    fixture.detectChanges();
    const options = Array.from(root.querySelectorAll<HTMLOptionElement>('select[name="startsAt"] option'))
      .map(option => option.value);
    expect(options).toContain('2090-01-02T11:00:00Z');
    expect(options).not.toContain('2090-01-02T10:00:00Z');
  });

  it('shows review aggregates in the doctor directory', async () => {
    api.get.mockImplementation((path: string) => path === '/doctors'
      ? of([{ ...doctors[0], averageRating: 4.5, reviewCount: 2 }])
      : of([]));
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('★ 4.5 · 2 reviews');
  });

  it('shows visible patient reviews and doctor responses on demand', async () => {
    api.get.mockImplementation((path: string) => path === '/doctors'
      ? of([doctors[0]])
      : of([{
        id: 8, rating: 5, comment: 'Helpful visit', createdAt: '2090-01-01T10:00:00Z',
        doctorResponse: 'Thank you for sharing.', doctorResponseAt: '2090-01-01T11:00:00Z',
      }]));
    const fixture = TestBed.createComponent(DoctorsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const root: HTMLElement = fixture.nativeElement;
    root.querySelector<HTMLButtonElement>('.doctor-row button')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.get).toHaveBeenCalledWith('/doctors/1/reviews');
    expect(root.textContent).toContain('Helpful visit');
    expect(root.textContent).toContain('Thank you for sharing.');
  });
});
