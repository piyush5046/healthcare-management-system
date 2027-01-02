import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { Notification } from '../core/models';

@Component({
  imports: [CommonModule, RouterLink],
  template: `
    <div class="page-heading"><div><div class="eyebrow">STAY IN THE LOOP</div><h1>Notifications</h1><p>Updates from your demo workspace.</p></div><button class="button secondary" type="button" (click)="load()" [disabled]="loading()">Refresh</button></div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    <section class="card"><div class="card-header"><div><div class="eyebrow">YOUR UPDATES</div><h2>Recent activity</h2></div><span class="count-pill">Latest 100</span></div>
      @if (loading()) { <div class="loading">Loading notifications…</div> } @else if (notifications().length === 0) { <div class="empty"><span class="empty-icon">◇</span><strong>All caught up</strong><p>New notifications will appear here.</p></div> }
      @for (notification of notifications(); track notification.id) {
        <div class="list-row">
          <div class="list-avatar">{{ notification.readAt ? '◇' : '●' }}</div>
          <div class="row-main">
            <strong>{{ label(notification.type) }}</strong>
            <small>{{ resourceLabel(notification.type) }} #{{ notification.resourceId }} · {{ notification.createdAt | date:'medium' }}</small>
            @if (notification.type === 'FHIR_SHARE_ACCESSED') { <a routerLink="/profile">Review your FHIR share</a> }
            @else if (notification.type === 'WAITLIST_SLOT_AVAILABLE') { <a routerLink="/waitlist">View waitlist</a> }
            @else if (notification.type === 'ALLERGY_REPORT_SUBMITTED') { <a routerLink="/doctor/shared-medical-history">Review allergy report</a> }
            @else if (notification.type === 'ALLERGY_REPORT_REVIEWED') { <a routerLink="/profile">View allergy report</a> }
            @else if (notification.type.startsWith('PRESCRIPTION_REFILL_') || notification.type === 'MEDICATION_DOSE_REPORTED' || notification.type === 'MEDICATION_DOSE_REVIEWED' || notification.type === 'MED_RECONCILIATION_REPORTED' || notification.type === 'MED_RECONCILIATION_REVIEWED') { <a routerLink="/medications">View medication activity</a> }
            @else if (notification.type === 'LAB_RESULT_FOLLOW_UP_REQUESTED') { <a routerLink="/doctor/lab-result-follow-ups">Review patient question</a> }
            @else if (notification.type === 'REFERRAL_CREATED' || notification.type === 'REFERRAL_STATUS_CHANGED' || notification.type === 'REFERRAL_OUTCOME_AVAILABLE') { <a routerLink="/referrals">View referral status</a> }
            @else if (notification.type === 'APPOINTMENT_BOOKED' || notification.type === 'APPOINTMENT_STATUS_CHANGED' || notification.type === 'APPOINTMENT_RESCHEDULED' || notification.type.startsWith('RESCHEDULE_REQUEST') || notification.type.startsWith('APPOINTMENT_REMINDER_') || notification.type === 'VISIT_SUMMARY_AVAILABLE' || notification.type === 'VISIT_FOLLOW_UP_REMINDER' || notification.type === 'LAB_RESULT_AVAILABLE' || notification.type === 'LAB_RESULT_FOLLOW_UP_RESPONDED' || notification.type === 'PRE_VISIT_INTAKE_AVAILABLE' || notification.type.startsWith('FOLLOW_UP_TASK_') || notification.type.startsWith('PREVENTIVE_CARE_')) {
              <a [routerLink]="['/appointments']" [queryParams]="{ appointmentId: notification.resourceId }">{{ notification.type === 'APPOINTMENT_RESCHEDULED' ? 'View rescheduling history' : notification.type.startsWith('RESCHEDULE_REQUEST') ? 'View rescheduling request' : notification.type === 'VISIT_SUMMARY_AVAILABLE' ? 'View visit summary' : notification.type === 'VISIT_FOLLOW_UP_REMINDER' ? 'View follow-up plan' : notification.type === 'LAB_RESULT_AVAILABLE' ? 'View lab result' : notification.type === 'LAB_RESULT_FOLLOW_UP_RESPONDED' ? 'View lab result follow-up' : notification.type === 'PRE_VISIT_INTAKE_AVAILABLE' ? 'Review pre-visit intake' : notification.type.startsWith('FOLLOW_UP_TASK_') ? 'View follow-up tasks' : notification.type.startsWith('PREVENTIVE_CARE_') ? 'View preventive-care item' : 'View appointment' }}</a>
            }
          </div>
          @if (!notification.readAt) { <button class="button subtle" type="button" [disabled]="busy()" (click)="markRead(notification)">Mark read</button> }
          @else { <span class="muted">Read</span> }
        </div>
      }
    </section>
  `,
})
export class NotificationsPage implements OnInit {
  private readonly api = inject(ApiService);
  protected readonly notifications = signal<Notification[]>([]);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  ngOnInit(): void { void this.load(); }
  protected label(value: string): string {
    return value === 'APPOINTMENT_BOOKED' ? 'Appointment booked' :
      value === 'APPOINTMENT_STATUS_CHANGED' ? 'Appointment status updated' :
      value === 'APPOINTMENT_RESCHEDULED' ? 'Appointment time changed' :
      value === 'APPOINTMENT_REMINDER_24_HOURS' ? 'Appointment starts in 24 hours' :
      value === 'APPOINTMENT_REMINDER_1_HOUR' ? 'Appointment starts in 1 hour' :
      value === 'WAITLIST_SLOT_AVAILABLE' ? 'A waitlisted slot is held for you for 15 minutes' :
      value === 'APPOINTMENT_TIME_OFF_CONFLICT' ? 'Doctor time off was reported for an appointment; it was not automatically cancelled' :
      value === 'RESCHEDULE_REQUESTED' ? 'A patient requested a new appointment time' :
      value === 'RESCHEDULE_REQUEST_ACCEPTED' ? 'Your doctor accepted your rescheduling request' :
      value === 'RESCHEDULE_REQUEST_DECLINED' ? 'Your doctor declined your rescheduling request' :
      value === 'RESCHEDULE_REQUEST_WITHDRAWN' ? 'A patient withdrew a rescheduling request' :
      value === 'VISIT_SUMMARY_AVAILABLE' ? 'Your visit summary is available or updated' :
      value === 'VISIT_FOLLOW_UP_REMINDER' ? 'Your follow-up date is today' :
      value === 'LAB_RESULT_AVAILABLE' ? 'A lab result is available or updated' :
      value === 'LAB_RESULT_FOLLOW_UP_REQUESTED' ? 'A patient asked you to follow up on a lab result' :
      value === 'LAB_RESULT_FOLLOW_UP_RESPONDED' ? 'Your doctor responded to your lab result question' :
      value === 'FOLLOW_UP_TASK_ASSIGNED' ? 'A new follow-up task was added for you' :
      value === 'FOLLOW_UP_TASK_DUE' ? 'An open follow-up task is due' :
      value === 'FOLLOW_UP_TASK_COMPLETED' ? 'Your patient completed a follow-up task' :
      value === 'FOLLOW_UP_TASK_HELP_REQUESTED' ? 'Your patient requested help with a follow-up task' :
      value === 'FOLLOW_UP_TASK_REOPENED' ? 'A follow-up task was reopened' :
      value === 'PRESCRIPTION_REFILL_REQUESTED' ? 'A patient requested a prescription refill review' :
      value === 'PRESCRIPTION_REFILL_APPROVED' ? 'Your refill request was approved for clinician follow-up' :
      value === 'PRESCRIPTION_REFILL_DECLINED' ? 'Your refill request was declined' :
      value === 'PRE_VISIT_INTAKE_AVAILABLE' ? 'A patient submitted or updated their pre-visit intake' :
      value === 'REFERRAL_CREATED' ? 'A specialist referral was created or assigned to your queue' :
      value === 'REFERRAL_STATUS_CHANGED' ? 'A specialist referral status was updated' :
      value === 'REFERRAL_OUTCOME_AVAILABLE' ? 'A specialist referral outcome is available' :
      value === 'MEDICATION_DOSE_REPORTED' ? 'A patient reported medication activity' :
      value === 'MEDICATION_DOSE_REVIEWED' ? 'Your clinician reviewed a medication dose report' :
      value === 'MED_RECONCILIATION_REPORTED' ? 'A patient submitted a medication status update' :
      value === 'MED_RECONCILIATION_REVIEWED' ? 'Your clinician reviewed your medication status update' :
      value === 'ALLERGY_REPORT_SUBMITTED' ? 'A patient submitted an allergy report for your review' :
      value === 'ALLERGY_REPORT_REVIEWED' ? 'Your clinician reviewed your allergy report' :
      value === 'FHIR_SHARE_ACCESSED' ? 'Your shared FHIR record was accessed by its selected recipient' :
      value === 'PREVENTIVE_CARE_ADDED' ? 'A clinician added a preventive-care item' :
      value === 'PREVENTIVE_CARE_STATUS_CHANGED' ? 'A patient updated a preventive-care item' :
      value.toLowerCase().replaceAll('_', ' ');
  }
  protected resourceLabel(value: string): string {
    return value.startsWith('INVOICE_') ? 'Invoice' :
      value.startsWith('PRESCRIPTION_REFILL_') ? 'Refill request' :
      value.startsWith('REFERRAL_') ? 'Referral' :
      value.startsWith('PREVENTIVE_CARE_') ? 'Preventive care' :
      value === 'MEDICATION_DOSE_REPORTED' ? 'Medication dose' :
      value === 'MEDICATION_DOSE_REVIEWED' ? 'Medication dose' :
      value === 'MED_RECONCILIATION_REPORTED' || value === 'MED_RECONCILIATION_REVIEWED' ? 'Medication status' :
      value === 'ALLERGY_REPORT_SUBMITTED' || value === 'ALLERGY_REPORT_REVIEWED' ? 'Allergy report' :
      value === 'FHIR_SHARE_ACCESSED' ? 'FHIR share' :
      value === 'WAITLIST_SLOT_AVAILABLE' ? 'Waitlist entry' : 'Appointment';
  }
  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try { this.notifications.set(await firstValueFrom(this.api.get<Notification[]>('/notifications'))); }
    catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.loading.set(false); }
  }
  protected async markRead(notification: Notification): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      const updated = await firstValueFrom(this.api.patch<Notification>(`/notifications/${notification.id}/read`));
      this.notifications.update(items => items.map(item => item.id === updated.id ? updated : item));
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
}
