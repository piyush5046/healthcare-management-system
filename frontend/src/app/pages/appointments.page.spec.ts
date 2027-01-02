import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { ApiService } from '../core/api.service';
import { formatLocalSlot } from '../core/appointment-slots';
import { AuthService } from '../core/auth.service';
import { FollowUpTask, LabOrder, PreventiveCareItem } from '../core/models';
import { AppointmentsPage } from './appointments.page';

describe('appointment rescheduling', () => {
  const original = { id: 1, patientId: 2, doctorId: 3, startsAt: '2090-01-02T09:00:00Z', status: 'SCHEDULED' };
  const target = '2090-01-02T10:00:00Z';
  const api = { get: vi.fn(), patch: vi.fn(), post: vi.fn(), put: vi.fn() };
  const auth = { account: vi.fn() };

  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2090, 0, 2));
    api.get.mockReset();
    api.patch.mockReset();
    api.post.mockReset();
    api.put.mockReset();
    auth.account.mockReturnValue({ id: 2, role: 'PATIENT' });
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([original]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      return path.includes('/slots?') ? of([target]) : of([]);
    });
    TestBed.configureTestingModule({
      imports: [AppointmentsPage],
      providers: [provideRouter([]), { provide: ApiService, useValue: api }, { provide: AuthService, useValue: auth }],
    });
  });
  afterEach(() => { vi.useRealTimers(); vi.unstubAllEnvs(); });

  it('reschedules to an early local slot from the preceding UTC day', async () => {
    vi.stubEnv('TZ', 'Asia/Kolkata');
    vi.setSystemTime(new Date(2090, 0, 2));
    const earlySlot = '2090-01-01T20:00:00Z';
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([original]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      return path.includes('/slots?') ? of([earlySlot]) : of([]);
    });
    api.patch.mockReturnValue(of({ ...original, startsAt: earlySlot }));
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Reschedule')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    const select = root.querySelector<HTMLSelectElement>('select[name="rescheduleStartsAt"]')!;
    expect(select.textContent).toContain('01:30 GMT+5:30');
    expect(api.get).toHaveBeenCalledWith('/doctors/3/slots?date=2090-01-01');
    expect(api.get).toHaveBeenCalledWith('/doctors/3/slots?date=2090-01-02');
    select.value = earlySlot;
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    root.querySelector<HTMLSelectElement>('select[name="rescheduleStartsAt"]')!
      .closest('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(api.patch).toHaveBeenCalledWith('/appointments/1/reschedule', { startsAt: earlySlot });
  });

  it('moves a scheduled visit and displays the updated time', async () => {
    api.patch.mockReturnValue(of({ ...original, startsAt: target }));
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Reschedule')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    const select = root.querySelector<HTMLSelectElement>('select[name="rescheduleStartsAt"]')!;
    select.value = target;
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    root.querySelector<HTMLSelectElement>('select[name="rescheduleStartsAt"]')!
      .closest('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.patch).toHaveBeenCalledWith('/appointments/1/reschedule', { startsAt: target });
    expect(root.textContent).toContain('Appointment rescheduled. Your doctor has been notified.');
    expect(root.querySelector('select[name="rescheduleStartsAt"]')).toBeNull();
    expect(root.textContent).toContain(formatLocalSlot(target));
  });

  it('keeps the original visit and reloads slots after a conflict', async () => {
    api.patch.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 409 })));
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Reschedule')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    const select = root.querySelector<HTMLSelectElement>('select[name="rescheduleStartsAt"]')!;
    select.value = target;
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    root.querySelector<HTMLSelectElement>('select[name="rescheduleStartsAt"]')!
      .closest('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('The slot or appointment has changed');
    expect(root.textContent).not.toContain('Appointment rescheduled.');
    expect(root.querySelector<HTMLSelectElement>('select[name="rescheduleStartsAt"]')!.value).toBe('');
    const slotCalls = api.get.mock.calls.filter(([path]) => path.startsWith('/doctors/3/slots'));
    expect(slotCalls.length).toBeGreaterThanOrEqual(2);
    expect(slotCalls.length % 2).toBe(0);
  });

  it('discards a slot response for an earlier date', async () => {
    const responses: Subject<string[]>[] = [];
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([original]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      const response = new Subject<string[]>();
      responses.push(response);
      return response;
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Reschedule')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const first = [...responses];
    const date = root.querySelector<HTMLInputElement>('input[name="rescheduleDate"]')!;
    date.value = '2090-01-03';
    date.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const second = responses.slice(first.length);
    second.forEach(response => { response.next(['2090-01-03T10:00:00Z']); response.complete(); });
    await fixture.whenStable();
    first.forEach(response => { response.next([target]); response.complete(); });
    await fixture.whenStable();
    fixture.detectChanges();
    const options = Array.from(root.querySelectorAll<HTMLOptionElement>('select[name="rescheduleStartsAt"] option'))
      .map(option => option.value);
    expect(options).toContain('2090-01-03T10:00:00Z');
    expect(options).not.toContain(target);
  });

  it('does not offer immediate rescheduling for confirmed visits or doctors', async () => {
    api.get.mockImplementation((path: string) => path === '/appointments'
      ? of([{ ...original, status: 'CONFIRMED' }]) : of([]));
    const patientFixture = TestBed.createComponent(AppointmentsPage);
    patientFixture.detectChanges();
    await patientFixture.whenStable();
    patientFixture.detectChanges();
    expect(patientFixture.nativeElement.textContent).not.toContain('Reschedule');
    patientFixture.destroy();
    auth.account.mockReturnValue({ id: 4, role: 'DOCTOR' });
    api.get.mockImplementation((path: string) => path === '/appointments' ? of([original]) : of([]));
    const doctorFixture = TestBed.createComponent(AppointmentsPage);
    doctorFixture.detectChanges();
    await doctorFixture.whenStable();
    doctorFixture.detectChanges();
    expect(doctorFixture.nativeElement.textContent).not.toContain('Reschedule');
  });

  it('allows the assigned doctor to mark a started appointment no-show', async () => {
    auth.account.mockReturnValue({ id: 3, role: 'DOCTOR' });
    const pastAppointment = { ...original, startsAt: '2090-01-01T09:00:00Z' };
    let status = 'SCHEDULED';
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([{ ...pastAppointment, status }]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      return of([]);
    });
    api.patch.mockImplementation((_path: string, body: { status: string }) => {
      status = body.status;
      return of({ ...pastAppointment, status });
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const markNoShow = Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Mark no-show');
    expect(markNoShow).toBeDefined();
    markNoShow!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.patch).toHaveBeenCalledWith('/appointments/1/status', { status: 'NO_SHOW' });
    expect(root.textContent).toContain('No-show');
    expect(root.textContent).toContain('Appointment marked as no-show.');
  });

  it('lets a patient check in during the check-in window', async () => {
    vi.setSystemTime(new Date('2090-01-02T08:45:00Z'));
    const appointment = { ...original, startsAt: '2090-01-02T09:00:00Z' };
    api.get.mockImplementation((path: string) => path === '/appointments'
      ? of([appointment])
      : path === '/doctors' ? of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]) : of([]));
    api.post.mockReturnValue(of({ ...appointment, checkedInAt: '2090-01-02T08:45:00Z' }));
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Check in')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/appointments/1/check-in', {});
    expect(root.textContent).toContain('Checked in');
    expect(root.textContent).toContain('Your doctor has been notified.');
  });

  it('shows a doctor waiting room and starts only checked-in visits', async () => {
    auth.account.mockReturnValue({ id: 3, role: 'DOCTOR' });
    const waiting = { ...original, status: 'CONFIRMED', checkedInAt: '2090-01-02T08:45:00Z' };
    let status = 'CONFIRMED';
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([{ ...waiting, status }]);
      if (path === '/appointments/waiting-room') return of(status === 'IN_PROGRESS' ? [] : [{ ...waiting, status }]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      return of([]);
    });
    api.patch.mockImplementation((_path: string, body: { status: string }) => {
      status = body.status;
      return of({ ...waiting, status });
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('1 waiting');
    expect(root.textContent).toContain('Patient #2');
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Start visit')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.patch).toHaveBeenCalledWith('/appointments/1/status', { status: 'IN_PROGRESS' });
    expect(root.textContent).toContain('Visit started.');
    expect(root.textContent).toContain('In progress');
    expect(root.textContent).toContain('No patients are checked in.');
  });

  it('filters appointments by status and inclusive local date range, and clears filters', async () => {
    const records = [
      { ...original, id: 11, startsAt: new Date(2090, 0, 1, 12).toISOString(), status: 'NO_SHOW' },
      { ...original, id: 12, startsAt: new Date(2090, 0, 2, 12).toISOString(), status: 'SCHEDULED' },
      { ...original, id: 13, startsAt: new Date(2090, 0, 3, 12).toISOString(), status: 'CANCELLED' },
      { ...original, id: 14, startsAt: new Date(2090, 0, 2, 13).toISOString(), status: 'IN_PROGRESS' },
    ];
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of(records);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      return of([]);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const status = root.querySelector<HTMLSelectElement>('select[name="appointmentStatusFilter"]')!;
    expect(status.textContent).toContain('No-show');
    status.value = 'NO_SHOW';
    status.dispatchEvent(new Event('change'));
    const from = root.querySelector<HTMLInputElement>('input[name="appointmentFromDate"]')!;
    from.value = '2090-01-01';
    from.dispatchEvent(new Event('input'));
    const through = root.querySelector<HTMLInputElement>('input[name="appointmentThroughDate"]')!;
    through.value = '2090-01-02';
    through.dispatchEvent(new Event('input'));
    fixture.detectChanges();

    expect(root.textContent).toContain('1 of 4 appointments');
    expect(root.textContent).toContain('No-show');
    expect(root.textContent).not.toContain('Appointment #12');
    expect(root.textContent).not.toContain('Appointment #13');
    expect(root.textContent).not.toContain('Appointment #14');

    const clear = Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'Clear filters')!;
    clear.click();
    fixture.detectChanges();
    expect(root.textContent).toContain('4 of 4 appointments');
  });

  it('shows doctor appointments in a timezone-aware week calendar with day navigation', async () => {
    auth.account.mockReturnValue({ id: 3, role: 'DOCTOR' });
    const records = [
      { ...original, id: 21, startsAt: '2090-01-03T09:00:00Z', status: 'SCHEDULED' },
      { ...original, id: 22, startsAt: '2090-01-05T14:00:00Z', status: 'NO_SHOW' },
      { ...original, id: 23, startsAt: '2090-01-10T09:00:00Z', status: 'CONFIRMED' },
    ];
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of(records);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'Asia/Kolkata' }]);
      return of([]);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Calendar')!.click();
    fixture.detectChanges();
    expect(root.textContent).toContain('Calendar times use your doctor time zone: Asia/Kolkata.');
    expect(root.querySelectorAll('.calendar-day')).toHaveLength(7);
    expect(root.textContent).toContain('Patient #2');
    expect(root.textContent).toContain('No-show');
    expect(root.querySelector('.calendar-event.no_show')).not.toBeNull();
    expect(root.textContent).toContain('14:30 GMT+5:30');
    expect(root.textContent).not.toContain('Patient #23');

    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Day view')!.click();
    fixture.detectChanges();
    expect(root.querySelectorAll('.calendar-day')).toHaveLength(1);
    const initialDay = fixture.componentInstance['calendarDates']()[0];
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Next')!.click();
    fixture.detectChanges();
    expect(fixture.componentInstance['calendarDates']()[0]).not.toBe(initialDay);

    Array.from(root.querySelectorAll<HTMLButtonElement>('.calendar-event'))
      .find(button => button.getAttribute('aria-label')?.includes('patient 2'))!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('Visit details');
    expect(api.get).toHaveBeenCalledWith('/appointments/21/activity');
  });

  it('uses the doctor profile timezone when the calendar has no appointments', async () => {
    auth.account.mockReturnValue({ id: 3, role: 'DOCTOR' });
    api.get.mockImplementation((path: string) => path === '/doctors'
      ? of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'Asia/Kolkata' }])
      : of([]));
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Calendar')!.click();
    fixture.detectChanges();
    expect(root.textContent).toContain('Calendar times use your doctor time zone: Asia/Kolkata.');
    expect(root.querySelectorAll('.calendar-day')).toHaveLength(7);
    expect(root.textContent).toContain('No appointments match this calendar period and status filter.');
  });

  it('lets a patient submit one review for a completed appointment', async () => {
    const completed = { ...original, id: 31, status: 'COMPLETED' };
    const savedReview = { id: 7, rating: 4, comment: 'Helpful doctor', createdAt: '2090-01-03T12:00:00Z' };
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([completed]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path === '/appointments/31/review') return of(null);
      if (path === '/appointments/31/visit-summary') return of(null);
      return of([]);
    });
    api.post.mockReturnValue(of(savedReview));
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.get).toHaveBeenCalledWith('/appointments/31/review');
    expect(root.textContent).toContain('Your doctor review');
    const rating = root.querySelector<HTMLSelectElement>('select[name="reviewRating"]')!;
    rating.value = Array.from(rating.options).find(option => option.textContent?.trim() === '4 stars')!.value;
    rating.dispatchEvent(new Event('change'));
    const comment = root.querySelector<HTMLTextAreaElement>('textarea[name="reviewComment"]')!;
    comment.value = 'Helpful doctor';
    comment.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const reviewForm = Array.from(root.querySelectorAll('form')).find(form => form.textContent?.includes('Submit review'))!;
    reviewForm.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/appointments/31/review', { rating: 4, comment: 'Helpful doctor' });
    expect(root.textContent).toContain('4 / 5 stars');
    expect(root.textContent).toContain('Helpful doctor');
    expect(root.querySelector('select[name="reviewRating"]')).toBeNull();
  });

  it('shows a completed visit summary to the patient', async () => {
    const completed = { ...original, id: 32, status: 'COMPLETED' };
    const summary = {
      appointmentId: 32,
      summary: 'Synthetic visit summary',
      followUpInstructions: 'Synthetic follow-up instructions',
      followUpDate: '2090-01-10',
      createdAt: '2090-01-02T10:00:00Z',
      updatedAt: '2090-01-02T10:00:00Z',
    };
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([completed]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path === '/appointments/32/visit-summary') return of(summary);
      return of([]);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(root.textContent).toContain('Synthetic visit summary');
    expect(root.textContent).toContain('Synthetic follow-up instructions');
    expect(root.textContent).toContain('2090-01-10');
    expect(root.querySelector('textarea[name="visitSummary"]')).toBeNull();
  });

  it('shows published lab results to the patient without doctor controls', async () => {
    const completed = { ...original, id: 34, status: 'COMPLETED' };
    const labOrder = {
      id: 5,
      appointmentId: 34,
      testName: 'Synthetic panel',
      instructions: 'Synthetic instructions',
      result: 'Synthetic result text',
      orderedAt: '2090-01-02T10:00:00Z',
      resultedAt: '2090-01-02T12:00:00Z',
      patientReviewedAt: null,
      followUpRequests: [],
    };
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([completed]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path === '/appointments/34/lab-orders') return of([labOrder]);
      if (path === '/appointments/34/visit-summary') return of(null);
      return of([]);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(root.textContent).toContain('Synthetic panel');
    expect(root.textContent).toContain('Synthetic result text');
    expect(root.querySelector('textarea[placeholder="Synthetic test result"]')).toBeNull();
  });

  it('lets a patient complete a follow-up task or request help', async () => {
    const completed = { ...original, id: 36, status: 'COMPLETED' };
    let tasks: FollowUpTask[] = [{
      id: 7,
      appointmentId: 36,
      title: 'Review the care plan',
      description: 'Synthetic task details',
      dueDate: '2090-01-05',
      status: 'OPEN',
      createdAt: '2090-01-02T10:00:00Z',
      updatedAt: '2090-01-02T10:00:00Z',
      completedAt: null,
    }];
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([completed]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path === '/appointments/36/follow-up-tasks') return of(tasks);
      if (path === '/appointments/36/visit-summary') return of(null);
      return of([]);
    });
    api.patch.mockImplementation((_path: string, body: { status: FollowUpTask['status'] }) => {
      tasks = [{ ...tasks[0], status: body.status,
        completedAt: body.status === 'COMPLETED' ? '2090-01-02T12:00:00Z' : null }];
      return of(tasks[0]);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Mark complete')!.click();
    await fixture.whenStable();
    await Promise.resolve();
    fixture.detectChanges();
    expect(api.patch).toHaveBeenCalledWith('/appointments/36/follow-up-tasks/7/status', { status: 'COMPLETED' });
    expect(root.textContent).toContain('Completed · Due');

    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Request help')!.click();
    await fixture.whenStable();
    await Promise.resolve();
    fixture.detectChanges();
    expect(api.patch).toHaveBeenLastCalledWith('/appointments/36/follow-up-tasks/7/status', { status: 'NEEDS_HELP' });
    expect(root.textContent).toContain('Help requested · Due');
  });

  it('lets the assigned doctor add a dated follow-up task', async () => {
    auth.account.mockReturnValue({ id: 3, role: 'DOCTOR' });
    const completed = { ...original, id: 37, status: 'COMPLETED' };
    const createdTask: FollowUpTask = {
      id: 8,
      appointmentId: 37,
      title: 'Review the care plan',
      description: 'Synthetic task details',
      dueDate: '2090-01-05',
      status: 'OPEN',
      createdAt: '2090-01-02T10:00:00Z',
      updatedAt: '2090-01-02T10:00:00Z',
      completedAt: null,
    };
    let tasks: FollowUpTask[] = [];
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([completed]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path === '/appointments/37/follow-up-tasks') return of(tasks);
      if (path === '/appointments/37/visit-summary') return of(null);
      return of([]);
    });
    api.post.mockImplementation((path: string) => {
      if (path === '/appointments/37/follow-up-tasks') {
        tasks = [createdTask];
        return of(createdTask);
      }
      return of(null);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    const title = root.querySelector<HTMLInputElement>('input[name="followUpTaskTitle"]')!;
    title.value = createdTask.title;
    title.dispatchEvent(new Event('input'));
    const dueDate = root.querySelector<HTMLInputElement>('input[name="followUpTaskDueDate"]')!;
    dueDate.value = createdTask.dueDate;
    dueDate.dispatchEvent(new Event('input'));
    const description = root.querySelector<HTMLTextAreaElement>('textarea[name="followUpTaskDescription"]')!;
    description.value = createdTask.description!;
    description.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const form = Array.from(root.querySelectorAll('form'))
      .find(candidate => candidate.textContent?.includes('Add follow-up task'))!;
    form.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    await Promise.resolve();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/appointments/37/follow-up-tasks', {
      title: createdTask.title,
      description: createdTask.description,
      dueDate: createdTask.dueDate,
    });
    expect(root.textContent).toContain('Review the care plan');
    expect(root.textContent).toContain('Follow-up task added.');
  });

  it('lets the assigned doctor order a test and publish its result', async () => {
    auth.account.mockReturnValue({ id: 3, role: 'DOCTOR' });
    const completed = { ...original, id: 35, status: 'COMPLETED' };
    const createdOrder = {
      id: 6,
      appointmentId: 35,
      testName: 'Synthetic panel',
      instructions: '',
      result: null,
      orderedAt: '2090-01-02T10:00:00Z',
      resultedAt: null,
      patientReviewedAt: null,
      followUpRequests: [],
    };
    const publishedOrder = { ...createdOrder, result: 'Synthetic result', resultedAt: '2090-01-02T12:00:00Z' };
    let orders: LabOrder[] = [];
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([completed]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path === '/appointments/35/lab-orders') return of(orders);
      if (path === '/appointments/35/visit-summary') return of(null);
      return of([]);
    });
    api.post.mockImplementation((path: string) => {
      if (path === '/appointments/35/lab-orders') {
        orders = [createdOrder];
        return of(createdOrder);
      }
      return of(null);
    });
    api.put.mockImplementation((path: string) => {
      if (path === '/appointments/35/lab-orders/6/result') {
        orders = [publishedOrder];
        return of(publishedOrder);
      }
      return of(null);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    const testName = root.querySelector<HTMLInputElement>('input[name="labTestName"]')!;
    testName.value = 'Synthetic panel';
    testName.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const orderForm = Array.from(root.querySelectorAll('form')).find(form => form.textContent?.includes('Add lab test'))!;
    orderForm.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    await Promise.resolve();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/appointments/35/lab-orders', {
      testName: 'Synthetic panel',
      instructions: '',
    });
    const resultField = root.querySelector<HTMLTextAreaElement>('textarea[placeholder="Synthetic test result"]')!;
    resultField.value = 'Synthetic result';
    resultField.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    resultField.closest('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.put).toHaveBeenCalledWith('/appointments/35/lab-orders/6/result', {
      result: 'Synthetic result',
    });
    expect(root.textContent).toContain('Synthetic result');
  });

  it('lets the assigned doctor refer a patient to another specialist', async () => {
    auth.account.mockReturnValue({ id: 3, role: 'DOCTOR' });
    const confirmed = { ...original, id: 36, status: 'CONFIRMED' };
    const referral = {
      id: 9,
      sourceAppointmentId: 36,
      patientId: 2,
      referringDoctorId: 3,
      referringDoctorName: 'Demo Doctor',
      receivingDoctorId: 4,
      receivingDoctorName: 'Demo Specialist',
      receivingSpecialization: 'Cardiology',
      reason: 'Synthetic referral reason',
      status: 'REQUESTED',
      createdAt: '2090-01-02T10:00:00Z',
      updatedAt: '2090-01-02T10:00:00Z',
    };
    let referrals: typeof referral[] = [];
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([confirmed]);
      if (path === '/doctors') return of([
        { id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' },
        { id: 4, name: 'Demo Specialist', specialization: 'Cardiology', timezone: 'UTC' },
      ]);
      if (path === '/appointments/36/referrals') return of(referrals);
      return of([]);
    });
    api.post.mockImplementation((path: string) => {
      if (path === '/appointments/36/referrals') {
        referrals = [referral];
        return of(referral);
      }
      return of(null);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    const recipient = root.querySelector<HTMLSelectElement>('select[name="receivingDoctorId"]')!;
    recipient.value = Array.from(recipient.options)
      .find(option => option.textContent?.includes('Demo Specialist'))!.value;
    recipient.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    const reason = root.querySelector<HTMLTextAreaElement>('textarea[name="referralReason"]')!;
    reason.value = 'Synthetic referral reason';
    reason.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    Array.from(root.querySelectorAll('form')).find(form => form.textContent?.includes('Create referral'))!
      .dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/appointments/36/referrals', {
      receivingDoctorId: 4,
      reason: 'Synthetic referral reason',
    });
    expect(root.textContent).toContain('Demo Specialist');
    expect(root.textContent).toContain('Specialist referral created');
  });

  it('lets the assigned doctor record a clinician-entered preventive-care item', async () => {
    auth.account.mockReturnValue({ id: 3, role: 'DOCTOR' });
    const confirmed = { ...original, id: 38, status: 'CONFIRMED' };
    const item: PreventiveCareItem = {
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
    let items: PreventiveCareItem[] = [];
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([confirmed]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path === '/appointments/38/preventive-care') return of(items);
      return of([]);
    });
    api.post.mockImplementation((path: string) => {
      if (path === '/appointments/38/preventive-care') {
        items = [item];
        return of(item);
      }
      return of(null);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    const title = root.querySelector<HTMLInputElement>('input[name="preventiveCareTitle"]')!;
    title.value = item.title;
    title.dispatchEvent(new Event('input'));
    const dueDate = root.querySelector<HTMLInputElement>('input[name="preventiveCareDueDate"]')!;
    dueDate.value = item.dueDate;
    dueDate.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    Array.from(root.querySelectorAll('form'))
      .find(form => form.textContent?.includes('Add preventive-care item'))!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/appointments/38/preventive-care', {
      category: 'SCREENING',
      title: 'Synthetic screening',
      dueDate: '2090-02-01',
    });
    expect(root.textContent).toContain('Synthetic screening');
    expect(root.textContent).toContain('Preventive-care item added');
  });

  it('lets a patient mark a published result reviewed and request doctor follow-up', async () => {
    const appointment = { ...original, status: 'CONFIRMED' };
    const order: LabOrder = {
      id: 8,
      appointmentId: appointment.id,
      testName: 'Synthetic panel',
      instructions: null,
      result: 'Synthetic result',
      orderedAt: '2090-01-01T10:00:00Z',
      resultedAt: '2090-01-02T10:00:00Z',
      patientReviewedAt: null,
      followUpRequests: [],
    };
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([appointment]);
      if (path === '/doctors') return of([]);
      if (path === '/appointments/1/lab-orders') return of([order]);
      return of([]);
    });
    api.put.mockReturnValue(of({ orderId: 8, reviewedAt: '2090-01-02T11:00:00Z' }));
    api.post.mockReturnValue(of({
      id: 17,
      patientMessage: 'Please clarify this synthetic result.',
      doctorResponse: null,
      status: 'PENDING',
      requestedAt: '2090-01-02T11:01:00Z',
      respondedAt: null,
    }));
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Mark result reviewed')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.put).toHaveBeenCalledWith('/appointments/1/lab-orders/8/review', {});
    expect(root.textContent).toContain('Lab result marked as reviewed.');
    expect(root.textContent).toContain('Marked reviewed');

    const question = root.querySelector<HTMLTextAreaElement>('textarea[placeholder="Ask your assigned doctor to follow up"]')!;
    question.value = 'Please clarify this synthetic result.';
    question.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const followUpForm = Array.from(root.querySelectorAll('form'))
      .find(form => form.textContent?.includes('Ask doctor to follow up'))!;
    followUpForm.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.post).toHaveBeenCalledWith('/appointments/1/lab-orders/8/follow-up-requests', {
      message: 'Please clarify this synthetic result.',
    });
    expect(root.textContent).toContain('Follow-up requested');
  });

  it('lets the assigned doctor publish a completed visit summary', async () => {
    auth.account.mockReturnValue({ id: 3, role: 'DOCTOR' });
    const completed = { ...original, id: 33, status: 'COMPLETED' };
    const summary = {
      appointmentId: 33,
      summary: 'Synthetic summary',
      followUpInstructions: 'Synthetic instructions',
      followUpDate: '2090-01-10',
      createdAt: '2090-01-02T10:00:00Z',
      updatedAt: '2090-01-02T10:00:00Z',
    };
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([completed]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path === '/appointments/33/visit-summary') return of(null);
      return of([]);
    });
    api.put.mockReturnValue(of(summary));
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    const summaryField = root.querySelector<HTMLTextAreaElement>('textarea[name="visitSummary"]')!;
    summaryField.value = summary.summary;
    summaryField.dispatchEvent(new Event('input'));
    const instructionsField = root.querySelector<HTMLTextAreaElement>('textarea[name="followUpInstructions"]')!;
    instructionsField.value = summary.followUpInstructions;
    instructionsField.dispatchEvent(new Event('input'));
    const followUpDate = root.querySelector<HTMLInputElement>('input[name="followUpDate"]')!;
    followUpDate.value = summary.followUpDate;
    followUpDate.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    summaryField.closest('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.put).toHaveBeenCalledWith('/appointments/33/visit-summary', {
      summary: summary.summary,
      followUpInstructions: summary.followUpInstructions,
      followUpDate: summary.followUpDate,
    });
    expect(root.textContent).toContain('Visit summary saved.');
    expect(root.textContent).toContain('Last updated');
  });

  it('opens the linked appointment and displays its rescheduling history', async () => {
    TestBed.overrideProvider(ActivatedRoute, { useValue: { snapshot: { queryParamMap: convertToParamMap({ appointmentId: '1' }) } } });
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([original]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path.endsWith('/reschedule-history')) return of([{
        id: 10, actorId: 2, actorRole: 'PATIENT', previousStartsAt: original.startsAt,
        newStartsAt: target, changedAt: '2027-01-01T10:00:00Z',
      }]);
      if (path.endsWith('/activity')) return of([{
        id: 'reschedule-10', action: 'APPOINTMENT_RESCHEDULED', actorId: 2, actorRole: 'PATIENT',
        previousStartsAt: original.startsAt, newStartsAt: target, createdAt: '2027-01-01T10:00:00Z',
      }]);
      return of([]);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    expect(TestBed.inject(ActivatedRoute).snapshot.queryParamMap.get('appointmentId')).toBe('1');
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(root.textContent).toContain('Changed by Patient #2');
    });
    expect(api.get).toHaveBeenCalledWith('/appointments/1/reschedule-history');
    expect(root.textContent).toContain('Rescheduling history');
    expect(root.textContent).toContain(`From ${formatLocalSlot(original.startsAt)}`);
    expect(root.textContent).toContain(`To ${formatLocalSlot(target)}`);
    expect(api.get).toHaveBeenCalledWith('/appointments/1/activity');
    expect(root.textContent).toContain('Appointment activity');
    expect(root.textContent).toContain('Appointment rescheduled');
    expect(root.textContent).toContain('Notes');
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Refresh history')!.click();
    await fixture.whenStable();
    expect(api.get.mock.calls.filter(([path]) => path.endsWith('/reschedule-history'))).toHaveLength(2);
  });

  it('shows read-only medical history to the assigned doctor before an upcoming visit', async () => {
    auth.account.mockReturnValue({ id: 3, role: 'DOCTOR' });
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([original]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path === '/appointments/1/medical-history') return of({
        allergies: 'Penicillin', conditions: 'Asthma',
      });
      return of([]);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.get).toHaveBeenCalledWith('/appointments/1/medical-history');
    expect(root.textContent).toContain('Patient medical history');
    expect(root.textContent).toContain('Penicillin');
    expect(root.textContent).toContain('Asthma');
    expect(root.querySelector('textarea[name="allergies"]')).toBeNull();
  });

  it('keeps visit details available when history fails and allows retry', async () => {
    let historyFails = true;
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([original]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path.endsWith('/reschedule-history') && historyFails) return throwError(() => new Error('offline'));
      return of([]);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('Retry loading history');
    expect(root.textContent).toContain('No notes yet.');
    historyFails = false;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.includes('Retry loading history'))!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('No rescheduling history recorded');
    expect(root.textContent).not.toContain('Retry loading history');
  });

  it('does not show an earlier appointment’s late history after switching visits', async () => {
    const firstHistory = new Subject<unknown[]>();
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([original, { ...original, id: 2 }]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path === '/appointments/1/reschedule-history') return firstHistory;
      if (path === '/appointments/2/reschedule-history') return of([{
        id: 20, actorId: 2, actorRole: 'PATIENT', previousStartsAt: original.startsAt,
        newStartsAt: target, changedAt: '2027-01-01T10:00:00Z',
      }]);
      return of([]);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const detailsButtons = Array.from(root.querySelectorAll('button'))
      .filter(button => button.textContent?.trim() === 'View details');
    detailsButtons[0].click();
    await fixture.whenStable();
    fixture.detectChanges();
    detailsButtons[1].click();
    await fixture.whenStable();
    firstHistory.next([{ id: 10, actorId: 999, actorRole: 'PATIENT', previousStartsAt: original.startsAt,
      newStartsAt: target, changedAt: '2027-01-01T10:00:00Z' }]);
    firstHistory.complete();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('Changed by Patient #2');
    expect(root.textContent).not.toContain('Patient #999');
  });

  it('lets a patient request and withdraw a new time for a confirmed visit', async () => {
    const confirmed = { ...original, status: 'CONFIRMED' };
    const pending = { id: 7, appointmentId: 1, proposedStartsAt: target, status: 'PENDING',
      requestedAt: '2027-01-01T10:00:00Z', resolvedAt: null };
    let submitted = false;
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([confirmed]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path.includes('/slots?')) return of([target]);
      if (path.endsWith('/reschedule-requests')) return of(submitted ? [pending] : []);
      return of([]);
    });
    api.post.mockImplementation((path: string) => {
      if (path.endsWith('/withdraw')) return of({ ...pending, status: 'WITHDRAWN', resolvedAt: '2027-01-01T11:00:00Z' });
      submitted = true;
      return of(pending);
    });
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Request a new time')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('The proposed slot is not reserved.');
    const select = root.querySelector<HTMLSelectElement>('select[name="rescheduleStartsAt"]')!;
    select.value = target;
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    root.querySelector<HTMLSelectElement>('select[name="rescheduleStartsAt"]')!
      .closest('form')!.dispatchEvent(new Event('submit'));
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(root.textContent).toContain('Request sent. Your appointment stays unchanged');
      expect(root.textContent).toContain('Withdraw request');
    });
    expect(api.post).toHaveBeenCalledWith('/appointments/1/reschedule-requests', { startsAt: target });
    expect(api.patch).not.toHaveBeenCalled();
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Withdraw request')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.post).toHaveBeenCalledWith('/appointments/1/reschedule-requests/7/withdraw', {});
    expect(root.textContent).toContain('WITHDRAWN');
    expect(root.textContent).toContain('Request a new time');
  });

  it('lets the doctor accept a pending request and updates the appointment', async () => {
    auth.account.mockReturnValue({ id: 4, role: 'DOCTOR' });
    const confirmed = { ...original, status: 'CONFIRMED' };
    const pending = { id: 7, appointmentId: 1, proposedStartsAt: target, status: 'PENDING',
      requestedAt: '2027-01-01T10:00:00Z', resolvedAt: null };
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([confirmed]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path.endsWith('/reschedule-requests')) return of([pending]);
      return of([]);
    });
    api.post.mockReturnValue(of({ ...pending, status: 'ACCEPTED', resolvedAt: '2027-01-01T11:00:00Z' }));
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('This slot is not reserved.');
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Accept request')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.post).toHaveBeenCalledWith('/appointments/1/reschedule-requests/7/accept', {});
    expect(root.textContent).toContain('Request accepted and appointment rescheduled.');
    expect(root.textContent).toContain(formatLocalSlot(target));
    expect(root.textContent).toContain('ACCEPTED');
    expect(root.textContent).not.toContain('Accept request');
  });

  it('keeps a request pending when approval conflicts with availability', async () => {
    auth.account.mockReturnValue({ id: 4, role: 'DOCTOR' });
    const pending = { id: 7, appointmentId: 1, proposedStartsAt: target, status: 'PENDING',
      requestedAt: '2027-01-01T10:00:00Z', resolvedAt: null };
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([{ ...original, status: 'CONFIRMED' }]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      return path.endsWith('/reschedule-requests') ? of([pending]) : of([]);
    });
    api.post.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 409 })));
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Accept request')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(root.textContent).toContain('The request or proposed slot has changed');
    expect(root.textContent).toContain('PENDING');
    expect(root.textContent).toContain('Decline request');
    expect(root.textContent).toContain(formatLocalSlot(original.startsAt));
    expect(root.textContent).not.toContain('Request accepted and appointment rescheduled.');
    api.post.mockReturnValue(of({ ...pending, status: 'DECLINED', resolvedAt: '2027-01-01T11:00:00Z' }));
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'Decline request')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.post).toHaveBeenCalledWith('/appointments/1/reschedule-requests/7/decline', {});
    expect(root.textContent).toContain('DECLINED');
    expect(root.textContent).toContain('Request declined.');
  });

  it('lets a patient submit a pre-visit intake and shows it to the assigned doctor', async () => {
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([original]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path === '/appointments/1/pre-visit-intake') return of(null);
      return of([]);
    });
    const intake = {
      appointmentId: 1,
      visitReason: 'Synthetic visit reason',
      recentUpdates: 'Synthetic updates',
      accessibilityNeeds: null,
      createdAt: '2090-01-01T10:00:00Z',
      updatedAt: '2090-01-01T10:00:00Z',
    };
    api.put.mockReturnValue(of(intake));
    const fixture = TestBed.createComponent(AppointmentsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    Array.from(root.querySelectorAll('button')).find(button => button.textContent?.trim() === 'View details')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(root.textContent).toContain('not automatically triaged');
    const reason = root.querySelector<HTMLTextAreaElement>('textarea[name="visitReason"]')!;
    reason.value = intake.visitReason;
    reason.dispatchEvent(new Event('input'));
    const updates = root.querySelector<HTMLTextAreaElement>('textarea[name="recentUpdates"]')!;
    updates.value = intake.recentUpdates;
    updates.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    reason.closest('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(api.put).toHaveBeenCalledWith('/appointments/1/pre-visit-intake', {
      visitReason: intake.visitReason,
      recentUpdates: intake.recentUpdates,
      accessibilityNeeds: '',
    });
    expect(root.textContent).toContain('Pre-visit intake saved.');

    auth.account.mockReturnValue({ id: 3, role: 'DOCTOR' });
    api.get.mockImplementation((path: string) => {
      if (path === '/appointments') return of([original]);
      if (path === '/doctors') return of([{ id: 3, name: 'Demo Doctor', specialization: 'General', timezone: 'UTC' }]);
      if (path === '/appointments/1/pre-visit-intake') return of(intake);
      return of([]);
    });
    const doctorFixture = TestBed.createComponent(AppointmentsPage);
    doctorFixture.detectChanges();
    await doctorFixture.whenStable();
    doctorFixture.detectChanges();
    const doctorRoot: HTMLElement = doctorFixture.nativeElement;
    Array.from(doctorRoot.querySelectorAll('button'))
      .find(button => button.textContent?.trim() === 'View details')!.click();
    await doctorFixture.whenStable();
    doctorFixture.detectChanges();

    expect(doctorRoot.textContent).toContain('Synthetic visit reason');
    expect(doctorRoot.textContent).toContain('Synthetic updates');
    expect(doctorRoot.querySelector('textarea[name="visitReason"]')).toBeNull();
  });
});
