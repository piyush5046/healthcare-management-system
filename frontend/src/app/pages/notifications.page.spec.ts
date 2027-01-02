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
      { id: 4, type: 'MEDICATION_DOSE_REPORTED', resourceId: 10, createdAt: '2030-01-04T10:00:00Z', readAt: null },
      { id: 5, type: 'MEDICATION_DOSE_REVIEWED', resourceId: 11, createdAt: '2030-01-05T10:00:00Z', readAt: null },
      { id: 6, type: 'MED_RECONCILIATION_REPORTED', resourceId: 12, createdAt: '2030-01-06T10:00:00Z', readAt: null },
      { id: 7, type: 'MED_RECONCILIATION_REVIEWED', resourceId: 13, createdAt: '2030-01-07T10:00:00Z', readAt: null },
      { id: 8, type: 'ALLERGY_REPORT_SUBMITTED', resourceId: 14, createdAt: '2030-01-08T10:00:00Z', readAt: null },
      { id: 9, type: 'ALLERGY_REPORT_REVIEWED', resourceId: 15, createdAt: '2030-01-09T10:00:00Z', readAt: null },
      { id: 10, type: 'REFERRAL_OUTCOME_AVAILABLE', resourceId: 16, createdAt: '2030-01-10T10:00:00Z', readAt: null },
      { id: 11, type: 'FHIR_SHARE_ACCESSED', resourceId: 17, createdAt: '2030-01-11T10:00:00Z', readAt: null },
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
      .toEqual(['View appointment', 'View appointment', 'View waitlist',
        'View medication activity', 'View medication activity',
        'View medication activity', 'View medication activity',
        'Review allergy report', 'View allergy report', 'View referral status', 'Review your FHIR share']);
    expect(root.textContent).toContain('A patient reported medication activity');
    expect(root.textContent).toContain('Medication dose #10');
    expect(root.textContent).toContain('Your clinician reviewed a medication dose report');
    expect(root.textContent).toContain('Medication dose #11');
    expect(root.textContent).toContain('A patient submitted a medication status update');
    expect(root.textContent).toContain('Your clinician reviewed your medication status update');
    expect(root.textContent).toContain('Medication status #12');
    expect(root.textContent).toContain('Medication status #13');
    expect(root.textContent).toContain('A patient submitted an allergy report for your review');
    expect(root.textContent).toContain('Your clinician reviewed your allergy report');
    expect(root.textContent).toContain('Allergy report #14');
    expect(root.textContent).toContain('Allergy report #15');
    expect(root.textContent).toContain('A specialist referral outcome is available');
    expect(root.textContent).toContain('Referral #16');
    expect(root.textContent).toContain('Your shared FHIR record was accessed by its selected recipient');
    expect(root.textContent).toContain('FHIR share #17');
  });

  it('labels and links appointment lifecycle notifications', async () => {
    api.get.mockReturnValue(of([
      { id: 1, type: 'APPOINTMENT_BOOKED', resourceId: 7, createdAt: '2030-01-01T10:00:00Z', readAt: null },
      { id: 2, type: 'APPOINTMENT_STATUS_CHANGED', resourceId: 8, createdAt: '2030-01-02T10:00:00Z', readAt: null },
      { id: 3, type: 'APPOINTMENT_RESCHEDULED', resourceId: 9, createdAt: '2030-01-03T10:00:00Z', readAt: null },
      { id: 4, type: 'VISIT_SUMMARY_AVAILABLE', resourceId: 10, createdAt: '2030-01-04T10:00:00Z', readAt: null },
      { id: 5, type: 'VISIT_FOLLOW_UP_REMINDER', resourceId: 11, createdAt: '2030-01-05T10:00:00Z', readAt: null },
      { id: 6, type: 'LAB_RESULT_AVAILABLE', resourceId: 12, createdAt: '2030-01-06T10:00:00Z', readAt: null },
      { id: 7, type: 'FOLLOW_UP_TASK_ASSIGNED', resourceId: 13, createdAt: '2030-01-07T10:00:00Z', readAt: null },
      { id: 8, type: 'FOLLOW_UP_TASK_DUE', resourceId: 14, createdAt: '2030-01-08T10:00:00Z', readAt: null },
      { id: 9, type: 'FOLLOW_UP_TASK_COMPLETED', resourceId: 15, createdAt: '2030-01-09T10:00:00Z', readAt: null },
      { id: 10, type: 'FOLLOW_UP_TASK_HELP_REQUESTED', resourceId: 16, createdAt: '2030-01-10T10:00:00Z', readAt: null },
      { id: 11, type: 'FOLLOW_UP_TASK_REOPENED', resourceId: 17, createdAt: '2030-01-11T10:00:00Z', readAt: null },
      { id: 12, type: 'PREVENTIVE_CARE_ADDED', resourceId: 18, createdAt: '2030-01-12T10:00:00Z', readAt: null },
      { id: 13, type: 'PREVENTIVE_CARE_STATUS_CHANGED', resourceId: 19, createdAt: '2030-01-13T10:00:00Z', readAt: null },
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
    expect(root.textContent).toContain('A new follow-up task was added for you');
    expect(root.textContent).toContain('An open follow-up task is due');
    expect(root.textContent).toContain('Your patient completed a follow-up task');
    expect(root.textContent).toContain('Your patient requested help with a follow-up task');
    expect(root.textContent).toContain('A follow-up task was reopened');
    expect(root.textContent).toContain('A clinician added a preventive-care item');
    expect(root.textContent).toContain('A patient updated a preventive-care item');
    expect(Array.from(root.querySelectorAll('a')).map(link => link.textContent?.trim()))
      .toEqual(['View appointment', 'View appointment', 'View rescheduling history',
        'View visit summary', 'View follow-up plan', 'View lab result', 'View follow-up tasks',
        'View follow-up tasks', 'View follow-up tasks', 'View follow-up tasks', 'View follow-up tasks',
        'View preventive-care item', 'View preventive-care item']);
    expect(root.textContent).toContain('Preventive care #18');
  });
});
