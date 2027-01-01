import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { NotificationsPage } from './notifications.page';

describe('notifications page', () => {
  const api = { get: vi.fn(), patch: vi.fn() };

  beforeEach(() => {
    api.get.mockReset();
    api.patch.mockReset();
    TestBed.configureTestingModule({
      imports: [NotificationsPage],
      providers: [{ provide: ApiService, useValue: api }, provideRouter([])],
    });
  });

  it('labels appointment reminders and links to the appointment', async () => {
    api.get.mockReturnValue(of([
      { id: 1, type: 'APPOINTMENT_REMINDER_24_HOURS', resourceId: 7, createdAt: '2030-01-01T10:00:00Z', readAt: null },
      { id: 2, type: 'APPOINTMENT_REMINDER_1_HOUR', resourceId: 8, createdAt: '2030-01-02T10:00:00Z', readAt: null },
      { id: 3, type: 'WAITLIST_SLOT_AVAILABLE', resourceId: 9, createdAt: '2030-01-03T10:00:00Z', readAt: null },
    ]));
    const fixture = TestBed.createComponent(NotificationsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('Appointment starts in 24 hours');
    expect(root.textContent).toContain('Appointment starts in 1 hour');
    expect(root.textContent).toContain('A waitlisted slot is held for you for 15 minutes');
    expect(Array.from(root.querySelectorAll('a')).map(link => link.textContent?.trim()))
      .toEqual(['View appointment', 'View appointment', 'View waitlist']);
  });

  it('labels and links appointment lifecycle notifications', async () => {
    api.get.mockReturnValue(of([
      { id: 1, type: 'APPOINTMENT_BOOKED', resourceId: 7, createdAt: '2030-01-01T10:00:00Z', readAt: null },
      { id: 2, type: 'APPOINTMENT_STATUS_CHANGED', resourceId: 8, createdAt: '2030-01-02T10:00:00Z', readAt: null },
      { id: 3, type: 'APPOINTMENT_RESCHEDULED', resourceId: 9, createdAt: '2030-01-03T10:00:00Z', readAt: null },
      { id: 4, type: 'VISIT_SUMMARY_AVAILABLE', resourceId: 10, createdAt: '2030-01-04T10:00:00Z', readAt: null },
      { id: 5, type: 'VISIT_FOLLOW_UP_REMINDER', resourceId: 11, createdAt: '2030-01-05T10:00:00Z', readAt: null },
      { id: 6, type: 'LAB_RESULT_AVAILABLE', resourceId: 12, createdAt: '2030-01-06T10:00:00Z', readAt: null },
    ]));
    const fixture = TestBed.createComponent(NotificationsPage);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const root: HTMLElement = fixture.nativeElement;
    expect(root.textContent).toContain('Appointment booked');
    expect(root.textContent).toContain('Appointment status updated');
    expect(root.textContent).toContain('Appointment time changed');
    expect(root.textContent).toContain('Your visit summary is available or updated');
    expect(root.textContent).toContain('Your follow-up date is today');
    expect(root.textContent).toContain('A lab result is available or updated');
    expect(Array.from(root.querySelectorAll('a')).map(link => link.textContent?.trim()))
      .toEqual(['View appointment', 'View appointment', 'View rescheduling history',
        'View visit summary', 'View follow-up plan', 'View lab result']);
  });
});
