import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { firstValueFrom, forkJoin, of } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { dateInTimezone, formatLocalSlot, localDate, localSlots, localTimeZone } from '../core/appointment-slots';
import { AuthService } from '../core/auth.service';
import { Appointment, AppointmentActivity, AppointmentStatus, Doctor, DoctorReview, FollowUpTask, FollowUpTaskStatus, LabOrder, LabResultFollowUpRequest, Note, PatientMedicalHistory, PreVisitIntake, Prescription, PreventiveCareCategory, PreventiveCareItem, PreventiveCareStatus, Referral, ReferralStatus, RescheduleHistory, RescheduleRequest, VisitSummary } from '../core/models';

@Component({
  imports: [CommonModule, FormsModule],
  template: `
    <div class="page-heading"><div><div class="eyebrow">YOUR VISITS</div><h1>Appointments</h1><p>{{ auth.account()?.role === 'DOCTOR' && viewMode === 'calendar' ? 'Calendar times use your doctor time zone: ' + calendarTimezone() + '.' : 'Visit times use your device time zone: ' + localTimeZone() + '.' }}</p></div><span class="count-pill">{{ displayedCount() }} of {{ appointments().length }} appointments</span></div>
    @if (auth.account()?.role === 'PATIENT') { <p class="muted">Check-in opens 30 minutes before your appointment and remains available for 30 minutes after it starts.</p> }
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    <div class="appointment-layout"><section class="card"><div class="card-header"><div><div class="eyebrow">SCHEDULE</div><h2>All appointments</h2></div><div class="actions"><button class="button subtle" type="button" (click)="load()" [disabled]="loading()">Refresh</button>@if (auth.account()?.role === 'DOCTOR') { <button class="button subtle" type="button" (click)="setViewMode('list')" [attr.aria-pressed]="viewMode === 'list'">List</button><button class="button subtle" type="button" (click)="setViewMode('calendar')" [attr.aria-pressed]="viewMode === 'calendar'">Calendar</button> }</div></div>
      @if (auth.account()?.role === 'DOCTOR') {
        <div class="detail-section waiting-room" aria-labelledby="waiting-room-heading">
          <div class="card-header"><div><div class="eyebrow">WAITING ROOM</div><h2 id="waiting-room-heading">Checked-in patients</h2></div><span class="count-pill">{{ waitingRoom().length }} waiting</span></div>
          @if (loading()) { <div class="loading">Loading waiting room…</div> }
          @else if (waitingRoom().length === 0) { <p class="muted">No patients are checked in.</p> }
          @else {
            @for (appointment of waitingRoom(); track appointment.id) {
              <div class="detail-item"><strong>Patient #{{ appointment.patientId }} · Appointment #{{ appointment.id }}</strong><p>{{ formatLocalSlot(appointment.startsAt) }}@if (appointment.checkedInAt) { · Checked in {{ appointment.checkedInAt | date:'shortTime' }} }</p><button class="button secondary" type="button" (click)="changeStatus(appointment, 'IN_PROGRESS')" [disabled]="busy()">Start visit</button></div>
            }
          }
        </div>
      }
      <div class="form-grid">
        <label>Status
          <select name="appointmentStatusFilter" [(ngModel)]="statusFilter">
            <option value="">All statuses</option>
            <option value="SCHEDULED">Scheduled</option>
            <option value="CONFIRMED">Confirmed</option>
            <option value="IN_PROGRESS">In progress</option>
            <option value="COMPLETED">Completed</option>
            <option value="CANCELLED">Cancelled</option>
            <option value="NO_SHOW">No-show</option>
          </select>
        </label>
        @if (viewMode === 'list' || auth.account()?.role !== 'DOCTOR') { <label>From date ({{ localTimeZone() }})<input name="appointmentFromDate" type="date" [(ngModel)]="fromDate"></label>
        <label>Through date ({{ localTimeZone() }})<input name="appointmentThroughDate" type="date" [(ngModel)]="throughDate"></label> }
        <div class="actions"><button class="button subtle" type="button" (click)="clearFilters()" [disabled]="!hasFilters()">Clear filters</button></div>
      </div>
      @if (invalidDateRange()) { <p class="notice error" role="alert">The start date must be on or before the end date.</p> }
      @if (loading()) { <div class="loading">Loading appointments…</div> }
      @else if (viewMode === 'calendar' && auth.account()?.role === 'DOCTOR') {
        <div class="calendar-toolbar"><button class="button subtle" type="button" (click)="shiftCalendar(-1)">Previous</button><button class="button subtle" type="button" (click)="goToToday()">Today</button><strong>{{ calendarHeading() }}</strong><button class="button subtle" type="button" (click)="shiftCalendar(1)">Next</button><button class="button subtle" type="button" (click)="calendarMode = calendarMode === 'week' ? 'day' : 'week'">{{ calendarMode === 'week' ? 'Day view' : 'Week view' }}</button></div>
        <div class="calendar-grid" [class.day-view]="calendarMode === 'day'">
          @for (date of calendarDates(); track date) {
            <section class="calendar-day" [class.today]="date === todayInDoctorTimezone()">
              <h3>{{ calendarDateLabel(date) }}</h3>
              @if (calendarAppointments(date).length === 0) { <p class="muted calendar-empty">No appointments</p> }
              @for (appointment of calendarAppointments(date); track appointment.id) {
                <button type="button" [ngClass]="'calendar-event ' + appointment.status.toLowerCase()" (click)="open(appointment)" [attr.aria-label]="calendarEventLabel(appointment)">
                  <span class="calendar-event-time">{{ formatLocalSlot(appointment.startsAt, calendarTimezone()) }}</span>
                  <strong>Patient #{{ appointment.patientId }}</strong>
                  <span class="badge" [class]="appointment.status.toLowerCase()">{{ statusLabel(appointment.status) }}</span>
                </button>
              }
            </section>
          }
        </div>
        @if (calendarDates().every(date => calendarAppointments(date).length === 0)) { <p class="muted">No appointments match this calendar period and status filter.</p> }
      } @else if (appointments().length === 0) { <div class="empty"><span class="empty-icon">▦</span><strong>No appointments yet</strong><p>Appointments will appear here when they’re booked.</p></div> }
      @else if (visibleAppointments().length === 0) { <div class="empty"><strong>No matching appointments</strong><p>Try changing or clearing the status and date filters.</p></div> }
      @else { @for (appointment of visibleAppointments(); track appointment.id) {
        <div class="appointment-row" [class.selected]="selected()?.id === appointment.id">
          <div class="appointment-title"><div class="list-avatar">✚</div><div class="row-main"><strong>{{ doctorName(appointment.doctorId) }}</strong><small>Appointment #{{ appointment.id }} · Patient #{{ appointment.patientId }}</small></div><span class="badge" [class]="appointment.status.toLowerCase()">{{ statusLabel(appointment.status) }}</span></div>
          <div class="appointment-meta">{{ formatLocalSlot(appointment.startsAt) }}</div>
          <div class="actions">
            @if (appointment.checkedInAt) { <span class="badge confirmed">Checked in</span> }
            @if (auth.account()?.role === 'PATIENT' && !appointment.checkedInAt && (appointment.status === 'SCHEDULED' || appointment.status === 'CONFIRMED') && canCheckIn(appointment)) { <button type="button" class="button secondary" (click)="checkIn(appointment)" [disabled]="busy()">Check in</button> }
            @if (auth.account()?.role !== 'ADMIN') { <button type="button" class="button subtle" (click)="open(appointment)" [disabled]="detailsLoading() || busy()">View details</button> }
            @if (auth.account()?.role === 'PATIENT' && appointment.status === 'SCHEDULED') { <button type="button" class="button secondary" (click)="startReschedule(appointment)" [disabled]="busy()">Reschedule</button> }
            @if (auth.account()?.role === 'DOCTOR' && appointment.status === 'SCHEDULED') { <button type="button" class="button secondary" (click)="changeStatus(appointment, 'CONFIRMED')" [disabled]="busy()">Confirm</button> }
            @if (auth.account()?.role === 'DOCTOR' && (appointment.status === 'CONFIRMED' || appointment.status === 'IN_PROGRESS')) { <button type="button" class="button secondary" (click)="changeStatus(appointment, 'COMPLETED')" [disabled]="busy()">Complete</button> }
            @if (auth.account()?.role === 'DOCTOR' && (appointment.status === 'SCHEDULED' || appointment.status === 'CONFIRMED') && canMarkNoShow(appointment)) { <button type="button" class="button secondary" (click)="changeStatus(appointment, 'NO_SHOW')" [disabled]="busy()">Mark no-show</button> }
            @if (auth.account()?.role !== 'ADMIN' && (appointment.status === 'SCHEDULED' || appointment.status === 'CONFIRMED')) { <button type="button" class="button subtle danger-text" (click)="changeStatus(appointment, 'CANCELLED')" [disabled]="busy()">Cancel visit</button> }
          </div>
        </div>
      } }
    </section>
    @if (rescheduling(); as appointment) {
      <section class="card"><div class="card-header"><div><div class="eyebrow">APPOINTMENT #{{ appointment.id }}</div><h2>{{ appointment.status === 'CONFIRMED' ? 'Request a new time' : 'Reschedule visit' }}</h2></div><button class="button subtle" type="button" (click)="closeReschedule()" [disabled]="busy()">Close</button></div>
        <p class="muted">Choose another available slot with {{ doctorName(appointment.doctorId) }}. Your current appointment stays in place {{ appointment.status === 'CONFIRMED' ? 'unless the doctor accepts the request' : 'until the change succeeds' }}.</p>
        <form #rescheduleForm="ngForm" (ngSubmit)="reschedule()" class="form-stack">
          <label>Local date<input name="rescheduleDate" type="date" required [(ngModel)]="rescheduleDate" (ngModelChange)="loadRescheduleSlots()" [disabled]="busy()"></label>
          @if (slotsLoading()) { <div class="loading">Loading available slots…</div> } @else if (rescheduleDate) {
            @if (slotsLoaded() && slots().length === 0) { <p class="muted">No available slots for this date.</p> }
            @if (!slotsLoaded()) { <button class="button secondary" type="button" (click)="loadRescheduleSlots()">Retry loading slots</button> }
            @if (slots().length) { <label>Available local time<select name="rescheduleStartsAt" required [(ngModel)]="rescheduleStartsAt" [disabled]="busy()"><option value="" disabled>Select a time</option>@for (slot of slots(); track slot) { <option [value]="slot">{{ formatLocalSlot(slot) }}</option> }</select></label> }
          }
          <small class="form-help">Your device time zone: {{ localTimeZone() }}. Each time includes its UTC offset. @if (appointment.status === 'CONFIRMED') { The proposed slot is not reserved. The doctor must accept it, and availability will be checked again. } @else { Availability may change before you submit. } The doctor will receive an in-app notification.</small>
          <button class="button primary wide" type="submit" [disabled]="rescheduleForm.invalid || !rescheduleStartsAt || slotsLoading() || busy()">{{ busy() ? 'Submitting…' : appointment.status === 'CONFIRMED' ? 'Send rescheduling request' : 'Reschedule appointment' }}</button>
        </form>
      </section>
    } @else if (selected(); as appointment) { <section class="card details-card"><div class="card-header"><div><div class="eyebrow">APPOINTMENT #{{ appointment.id }}</div><h2>Visit details</h2></div><button class="button subtle" type="button" (click)="close()" [disabled]="busy()">Close</button></div>
      <div class="detail-section"><h3>Rescheduling requests</h3>
        @if (requestsLoading()) { <div class="loading">Loading requests…</div> }
        @else if (requestsError()) { <p class="notice error" role="alert">{{ requestsError() }}</p><button class="button secondary" type="button" (click)="loadRequests(appointment.id)">Retry loading requests</button> }
        @else {
          <button class="button subtle" type="button" (click)="loadRequests(appointment.id)" [disabled]="busy()">Refresh requests</button>
          @if (requests().length === 0) { <p class="muted">No rescheduling requests.</p> }
          @for (request of requests(); track request.id) {
            <div class="detail-item"><strong>{{ request.status }}</strong><p>Proposed: {{ formatLocalSlot(request.proposedStartsAt) }}</p><small>Requested {{ request.requestedAt | date:'medium' }}@if (request.resolvedAt) { · Updated {{ request.resolvedAt | date:'medium' }} }</small>
              @if (request.status === 'CLOSED') { <p class="muted">Closed because the appointment was cancelled or completed.</p> }
              @if (request.status === 'PENDING') {
                <p class="muted">This slot is not reserved.</p><div class="actions">
                  @if (auth.account()?.role === 'DOCTOR') { <button class="button secondary" type="button" (click)="decideRequest(appointment, request, 'accept')" [disabled]="busy()">Accept request</button><button class="button subtle" type="button" (click)="decideRequest(appointment, request, 'decline')" [disabled]="busy()">Decline request</button> }
                  @if (auth.account()?.role === 'PATIENT') { <button class="button subtle" type="button" (click)="decideRequest(appointment, request, 'withdraw')" [disabled]="busy()">Withdraw request</button> }
                </div>
              }
            </div>
          }
          @if (auth.account()?.role === 'PATIENT' && appointment.status === 'CONFIRMED' && !hasPendingRequest()) { <button class="button secondary" type="button" (click)="startReschedule(appointment)" [disabled]="busy()">Request a new time</button> }
        }
      </div>
      <div class="detail-section"><h3>Appointment activity</h3>
        @if (activityLoading()) { <div class="loading">Loading activity…</div> }
        @else if (activityError()) { <p class="notice error" role="alert">{{ activityError() }}</p><button class="button secondary" type="button" (click)="loadActivity(appointment.id)">Retry loading activity</button> }
        @else {
          <button class="button subtle" type="button" (click)="loadActivity(appointment.id)">Refresh activity</button>
          @if (activity().length === 0) { <p class="muted">No appointment activity recorded yet.</p> }
          @for (event of activity(); track event.id) {
            <div class="detail-item">
              <strong>{{ activityLabel(event.action) }}</strong>
              @if (event.previousStartsAt && event.newStartsAt) { <p>From {{ formatLocalSlot(event.previousStartsAt) }}<br>To {{ formatLocalSlot(event.newStartsAt) }}</p> }
              <small>{{ event.actorRole | titlecase }} #{{ event.actorId }} · {{ event.createdAt | date:'medium' }}</small>
            </div>
          }
        }
      </div>
      <div class="detail-section"><h3>Rescheduling history</h3>
        @if (historyLoading()) { <div class="loading">Loading history…</div> }
        @else if (historyError()) { <p class="notice error" role="alert">{{ historyError() }}</p><button class="button secondary" type="button" (click)="loadHistory(appointment.id)">Retry loading history</button> }
        @else {
          <button class="button subtle" type="button" (click)="loadHistory(appointment.id)">Refresh history</button>
          @if (history().length === 0) { <p class="muted">No rescheduling history recorded. Changes made before history was enabled are unavailable.</p> }
          @else { @for (change of history(); track change.id) { <div class="detail-item"><p>From {{ formatLocalSlot(change.previousStartsAt) }}<br>To {{ formatLocalSlot(change.newStartsAt) }}</p><small>Changed by {{ change.actorRole | titlecase }} #{{ change.actorId }} · {{ change.changedAt | date:'medium' }}</small></div> } }
        }
      </div>
      @if (detailsLoading()) { <div class="loading">Loading visit details…</div> }
      @if (detailsReady()) {
        <div class="detail-section"><h3>Pre-visit intake</h3>
          <p class="form-help">Patient-authored information for this visit. It is not automatically triaged or used to provide diagnoses. Use synthetic data only.</p>
          @if (preVisitIntake(); as intake) {
            @if (!canEditPreVisitIntake(appointment)) {
              <div class="detail-item"><strong>Reason for visit</strong><p class="preserve-lines">{{ intake.visitReason }}</p></div>
              @if (intake.recentUpdates) { <div class="detail-item"><strong>Recent updates</strong><p class="preserve-lines">{{ intake.recentUpdates }}</p></div> }
              @if (intake.accessibilityNeeds) { <div class="detail-item"><strong>Accessibility needs</strong><p class="preserve-lines">{{ intake.accessibilityNeeds }}</p></div> }
              <small class="muted">Last updated {{ intake.updatedAt | date:'medium' }}</small>
            }
          } @else if (auth.account()?.role === 'DOCTOR') {
            <p class="muted">The patient has not submitted a pre-visit intake.</p>
          }
          @if (canEditPreVisitIntake(appointment)) {
            <form #preVisitIntakeForm="ngForm" (ngSubmit)="savePreVisitIntake(appointment)" class="form-stack">
              <label>Reason for visit<textarea name="visitReason" required maxlength="1000" rows="3" [(ngModel)]="preVisitIntakeDraft.visitReason" placeholder="What would you like to discuss?"></textarea></label>
              <label>Recent updates (optional)<textarea name="recentUpdates" maxlength="3000" rows="3" [(ngModel)]="preVisitIntakeDraft.recentUpdates" placeholder="Patient-provided updates relevant to this appointment"></textarea></label>
              <label>Accessibility needs (optional)<textarea name="accessibilityNeeds" maxlength="1000" rows="2" [(ngModel)]="preVisitIntakeDraft.accessibilityNeeds"></textarea></label>
              <button class="button secondary" type="submit" [disabled]="preVisitIntakeForm.invalid || busy()">{{ preVisitIntake() ? 'Update intake' : 'Submit intake' }}</button>
            </form>
          } @else if (auth.account()?.role === 'PATIENT' && !preVisitIntake()) {
            <p class="muted">Intake can be submitted before a scheduled or confirmed appointment.</p>
          }
        </div>
        @if (canViewMedicalHistory(appointment)) {
          <div class="detail-section"><h3>Patient medical history</h3>
            <p class="form-help">Patient-provided demo information; it may be incomplete. Use synthetic data only.</p>
            @if (medicalHistoryLoading()) { <div class="loading">Loading medical history…</div> }
            @else if (medicalHistoryError()) { <p class="notice error" role="alert">{{ medicalHistoryError() }}</p><button class="button secondary" type="button" (click)="loadMedicalHistory(appointment.id)">Retry loading medical history</button> }
            @else if (medicalHistory(); as history) {
              <div class="detail-item"><strong>Allergies</strong><p>{{ history.allergies || 'None listed' }}</p></div>
              <div class="detail-item"><strong>Ongoing conditions</strong><p>{{ history.conditions || 'None listed' }}</p></div>
            }
          </div>
        }
        <div class="detail-section"><h3>Notes</h3>@if (notes().length === 0) { <p class="muted">No notes yet.</p> } @for (note of notes(); track note.id) { <div class="detail-item"><p>{{ note.content }}</p><small>{{ note.createdAt | date:'medium' }}</small></div> }</div>
        <div class="detail-section"><h3>Prescriptions</h3>@if (prescriptions().length === 0) { <p class="muted">No prescriptions yet.</p> } @for (prescription of prescriptions(); track prescription.id) { <div class="detail-item"><strong>{{ prescription.medication }}</strong><p>{{ prescription.dosage }} · {{ prescription.instructions }}</p></div> }</div>
        <div class="detail-section"><h3>Specialist referrals</h3>
          <p class="form-help">Demo referral records only. Use synthetic information; status updates do not provide clinical advice.</p>
          @if (referrals().length === 0) { <p class="muted">No specialist referrals have been created for this visit.</p> }
          @for (referral of referrals(); track referral.id) {
            <div class="detail-item">
              <strong>{{ referral.receivingDoctorName }} · {{ referral.receivingSpecialization }}</strong>
              <p>Status: {{ referralStatusLabel(referral.status) }}</p>
              <p class="preserve-lines">{{ referral.reason }}</p>
              <small>Updated {{ referral.updatedAt | date:'medium' }}</small>
            </div>
          }
          @if (canCreateReferral(appointment)) {
            <form #referralForm="ngForm" (ngSubmit)="createReferral(appointment)" class="form-stack">
              <label>Refer to<select name="receivingDoctorId" required [(ngModel)]="referralDraft.receivingDoctorId">
                <option [ngValue]="null" disabled>Choose a specialist</option>
                @for (doctor of doctors(); track doctor.id) { @if (doctor.id !== appointment.doctorId) { <option [ngValue]="doctor.id">{{ doctor.name }} · {{ doctor.specialization }}</option> } }
              </select></label>
              <label>Referral reason<textarea name="referralReason" required maxlength="1000" rows="3" [(ngModel)]="referralDraft.reason" placeholder="Synthetic reason for the specialist referral"></textarea></label>
              <button class="button secondary" type="submit" [disabled]="referralForm.invalid || busy()">Create referral</button>
            </form>
          }
        </div>
        <div class="detail-section"><h3>Preventive care</h3>
          <p class="form-help">Clinician-entered demo reminders only. Confirm screening and vaccination plans with your healthcare professional.</p>
          @if (preventiveCareItems().length === 0) { <p class="muted">No preventive-care items have been recorded for this visit.</p> }
          @for (item of preventiveCareItems(); track item.id) {
            <div class="detail-item">
              <strong>{{ item.title }}</strong>
              <small>{{ preventiveCareCategoryLabel(item.category) }} · Due {{ item.dueDate | date:'longDate':'UTC' }} · {{ preventiveCareStatusLabel(item.status) }}</small>
            </div>
          }
          @if (canCreatePreventiveCare(appointment)) {
            <form #preventiveCareForm="ngForm" (ngSubmit)="createPreventiveCare(appointment)" class="form-stack">
              <label>Category<select name="preventiveCareCategory" required [(ngModel)]="preventiveCareDraft.category">
                <option value="SCREENING">Screening</option>
                <option value="VACCINATION">Vaccination</option>
                <option value="OTHER">Other</option>
              </select></label>
              <label>Screening or vaccination<input name="preventiveCareTitle" required maxlength="200" [(ngModel)]="preventiveCareDraft.title" placeholder="Clinician-entered item"></label>
              <label>Due date<input name="preventiveCareDueDate" type="date" required [(ngModel)]="preventiveCareDraft.dueDate"></label>
              <button class="button secondary" type="submit" [disabled]="preventiveCareForm.invalid || busy()">Add preventive-care item</button>
            </form>
          }
        </div>
        <div class="detail-section"><h3>Lab tests and results</h3>
          <p class="form-help">Demo records only. Results are shared with the patient and assigned doctor.</p>
          @if (labOrders().length === 0) { <p class="muted">No lab tests have been ordered for this visit.</p> }
          @for (order of labOrders(); track order.id) {
            <div class="detail-item">
              <strong>{{ order.testName }}</strong>
              @if (order.instructions) { <p class="preserve-lines">{{ order.instructions }}</p> }
              @if (order.result) {
                <p><strong>Result</strong></p>
                <p class="preserve-lines">{{ order.result }}</p>
                <small>Published {{ order.resultedAt | date:'medium' }}</small>
                @if (auth.account()?.role === 'PATIENT') {
                  @if (order.patientReviewedAt) { <p class="muted">Marked reviewed {{ order.patientReviewedAt | date:'medium' }}</p> }
                  @else { <button class="button secondary" type="button" (click)="markLabResultReviewed(appointment, order)" [disabled]="busy()">Mark result reviewed</button> }
                  @for (request of order.followUpRequests; track request.id) {
                    <div class="detail-item">
                      <strong>{{ request.status === 'PENDING' ? 'Follow-up requested' : 'Doctor replied' }}</strong>
                      @if (request.patientMessage) { <p class="preserve-lines">Your question: {{ request.patientMessage }}</p> }
                      @if (request.doctorResponse) { <p class="preserve-lines">Doctor response: {{ request.doctorResponse }}</p> }
                      <small>{{ request.status === 'PENDING' ? 'Requested' : 'Answered' }} {{ (request.respondedAt || request.requestedAt) | date:'medium' }}</small>
                    </div>
                  }
                  @if (!hasPendingLabFollowUp(order)) {
                    <form (ngSubmit)="requestLabResultFollowUp(appointment, order)" class="form-stack">
                      <label>Question for your doctor (optional)<textarea [name]="'labFollowUp-' + order.id" maxlength="1000" rows="2" [value]="labResultFollowUpMessages[order.id] ?? ''" (input)="updateLabResultFollowUpMessage(order.id, $event)" placeholder="Ask your assigned doctor to follow up"></textarea></label>
                      <button class="button secondary" type="submit" [disabled]="busy()">Ask doctor to follow up</button>
                    </form>
                  }
                }
              } @else { <p class="muted">The result has not been published yet.</p> }
              @if (auth.account()?.role === 'DOCTOR' && (appointment.status === 'CONFIRMED' || appointment.status === 'IN_PROGRESS' || appointment.status === 'COMPLETED')) {
                <form #labResultForm="ngForm" (ngSubmit)="publishLabResult(appointment, order)" class="form-stack">
                  <label>{{ order.result ? 'Update result' : 'Publish result' }}<textarea [name]="'labResult-' + order.id" required maxlength="10000" rows="4" [(ngModel)]="labResultDrafts[order.id]" placeholder="Synthetic test result"></textarea></label>
                  <small class="form-help">Publishing or correcting a result notifies the patient. Use synthetic data only.</small>
                  <button class="button secondary" type="submit" [disabled]="labResultForm.invalid || busy()">{{ order.result ? 'Update result' : 'Publish result' }}</button>
                </form>
              }
            </div>
          }
          @if (auth.account()?.role === 'DOCTOR' && (appointment.status === 'CONFIRMED' || appointment.status === 'IN_PROGRESS' || appointment.status === 'COMPLETED')) {
            <form #labOrderForm="ngForm" (ngSubmit)="createLabOrder(appointment)" class="form-stack">
              <label>Test name<input name="labTestName" required maxlength="200" [(ngModel)]="labOrderDraft.testName"></label>
              <label>Instructions (optional)<textarea name="labInstructions" maxlength="1000" rows="2" [(ngModel)]="labOrderDraft.instructions"></textarea></label>
              <button class="button secondary" type="submit" [disabled]="labOrderForm.invalid || busy()">Add lab test</button>
            </form>
          }
        </div>
        <div class="detail-section"><h3>Follow-up tasks</h3>
          <p class="form-help">Synthetic tasks only. Your doctor can track follow-up progress without automated medical advice.</p>
          @if (followUpTasks().length === 0) { <p class="muted">No follow-up tasks have been added.</p> }
          @for (task of followUpTasks(); track task.id) {
            <div class="detail-item">
              <strong>{{ task.title }}</strong>
              <p>{{ taskStatusLabel(task.status) }} · Due {{ task.dueDate | date:'longDate':'UTC' }}</p>
              @if (task.description) { <p class="preserve-lines">{{ task.description }}</p> }
              @if (auth.account()?.role === 'PATIENT' && task.status !== 'COMPLETED') {
                <button class="button secondary" type="button" (click)="changeFollowUpTaskStatus(appointment, task, 'COMPLETED')" [disabled]="busy()">Mark complete</button>
              }
              @if (auth.account()?.role === 'PATIENT' && task.status !== 'NEEDS_HELP') {
                <button class="button subtle" type="button" (click)="changeFollowUpTaskStatus(appointment, task, 'NEEDS_HELP')" [disabled]="busy()">Request help</button>
              }
              @if (auth.account()?.role === 'DOCTOR' && task.status !== 'OPEN') {
                <button class="button subtle" type="button" (click)="changeFollowUpTaskStatus(appointment, task, 'OPEN')" [disabled]="busy()">Reopen task</button>
              }
            </div>
          }
          @if (auth.account()?.role === 'DOCTOR' && appointment.status === 'COMPLETED') {
            <form #followUpTaskForm="ngForm" (ngSubmit)="createFollowUpTask(appointment)" class="form-stack">
              <label>Task<input name="followUpTaskTitle" required maxlength="200" [(ngModel)]="followUpTaskDraft.title" placeholder="Synthetic follow-up task"></label>
              <label>Details (optional)<textarea name="followUpTaskDescription" maxlength="2000" rows="2" [(ngModel)]="followUpTaskDraft.description"></textarea></label>
              <label>Due date<input name="followUpTaskDueDate" type="date" required [(ngModel)]="followUpTaskDraft.dueDate"></label>
              <button class="button secondary" type="submit" [disabled]="followUpTaskForm.invalid || busy()">Add follow-up task</button>
            </form>
          }
        </div>
        @if (appointment.status === 'COMPLETED') {
          <div class="detail-section"><h3>Visit summary</h3>
            @if (auth.account()?.role === 'DOCTOR') {
              <p class="form-help">Use synthetic demo information only. The patient can view this summary after the visit.</p>
              <form #visitSummaryForm="ngForm" (ngSubmit)="saveVisitSummary(appointment)" class="form-stack">
                <label>Summary<textarea name="visitSummary" required maxlength="5000" rows="4" [(ngModel)]="visitSummaryText" placeholder="Summary of the completed visit"></textarea></label>
                <label>Follow-up instructions<textarea name="followUpInstructions" required maxlength="5000" rows="4" [(ngModel)]="followUpInstructions" placeholder="Instructions for the patient"></textarea></label>
                <label>Follow-up date (optional)<input name="followUpDate" type="date" [(ngModel)]="followUpDate"></label>
                <small class="form-help">If selected, the patient receives an in-app reminder on this UTC calendar date.</small>
                <button class="button secondary" type="submit" [disabled]="visitSummaryForm.invalid || busy()">{{ busy() ? 'Saving…' : visitSummary() ? 'Update summary' : 'Publish summary' }}</button>
              </form>
              @if (visitSummary(); as savedSummary) { <small class="muted">Last updated {{ savedSummary.updatedAt | date:'medium' }}</small> }
            } @else if (visitSummary(); as savedSummary) {
              <div class="detail-item"><strong>Summary</strong><p class="preserve-lines">{{ savedSummary.summary }}</p></div>
              <div class="detail-item"><strong>Follow-up instructions</strong><p class="preserve-lines">{{ savedSummary.followUpInstructions }}</p></div>
              @if (savedSummary.followUpDate) { <div class="detail-item"><strong>Follow-up date</strong><p>{{ savedSummary.followUpDate }}</p></div> }
              <small class="muted">Updated {{ savedSummary.updatedAt | date:'medium' }}</small>
            } @else { <p class="muted">Your doctor has not shared a visit summary yet.</p> }
          </div>
        }
        @if (auth.account()?.role === 'DOCTOR' && (appointment.status === 'CONFIRMED' || appointment.status === 'IN_PROGRESS' || appointment.status === 'COMPLETED')) {
          <div class="detail-section"><h3>Add a note</h3><form #noteForm="ngForm" (ngSubmit)="addNote(appointment)" class="form-stack"><label>Note<textarea name="content" required maxlength="2000" rows="3" [(ngModel)]="note" placeholder="Synthetic demo note"></textarea></label><button class="button secondary" type="submit" [disabled]="noteForm.invalid || busy()">Add note</button></form></div>
          <div class="detail-section"><h3>Add a prescription</h3><form #prescriptionForm="ngForm" (ngSubmit)="addPrescription(appointment)" class="form-stack"><label>Medication<input name="medication" required maxlength="200" [(ngModel)]="prescription.medication"></label><label>Dosage<input name="dosage" required maxlength="200" [(ngModel)]="prescription.dosage"></label><label>Instructions<textarea name="instructions" required maxlength="1000" rows="2" [(ngModel)]="prescription.instructions"></textarea></label><button class="button secondary" type="submit" [disabled]="prescriptionForm.invalid || busy()">Add prescription</button></form></div>
        }
      }
      @if (auth.account()?.role === 'PATIENT' && appointment.status === 'COMPLETED') {
        <div class="detail-section"><h3>Your doctor review</h3>
          @if (reviewLoading()) { <div class="loading">Loading review…</div> }
          @else if (reviewError()) { <p class="notice error" role="alert">{{ reviewError() }}</p><button class="button secondary" type="button" (click)="loadReview(appointment.id)">Retry loading review</button> }
          @else if (review(); as savedReview) { <div class="detail-item review-summary"><strong>{{ savedReview.rating }} / 5 stars</strong>@if (savedReview.comment) { <p>{{ savedReview.comment }}</p> }<small>Submitted {{ savedReview.createdAt | date:'medium' }}</small></div> }
          @else { <form #reviewForm="ngForm" (ngSubmit)="submitReview(appointment)" class="form-stack"><label>Rating<select name="reviewRating" required [(ngModel)]="reviewRating">@for (rating of [5, 4, 3, 2, 1]; track rating) { <option [ngValue]="rating">{{ rating }} star{{ rating === 1 ? '' : 's' }}</option> }</select></label><label>Comment (optional)<textarea name="reviewComment" maxlength="1000" rows="3" [(ngModel)]="reviewComment" placeholder="Share a brief note about your visit"></textarea></label><button class="button secondary" type="submit" [disabled]="reviewForm.invalid || reviewSubmitting()">{{ reviewSubmitting() ? 'Submitting…' : 'Submit review' }}</button></form> }
        </div>
      }
    </section>     } @else if (auth.account()?.role !== 'ADMIN') { <section class="card details-placeholder"><span class="empty-icon">◫</span><h2>Visit details</h2><p>Select an appointment to view its rescheduling history, notes, prescriptions and lab results.</p></section> }
    </div>
  `,
})
export class AppointmentsPage implements OnInit, OnDestroy {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(ApiService);
  private readonly route = inject(ActivatedRoute);
  protected readonly appointments = signal<Appointment[]>([]);
  protected statusFilter: AppointmentStatus | '' = '';
  protected fromDate = '';
  protected throughDate = '';
  protected viewMode: 'list' | 'calendar' = 'list';
  protected calendarMode: 'day' | 'week' = 'week';
  protected calendarDate = '';
  protected readonly doctors = signal<Doctor[]>([]);
  protected readonly selected = signal<Appointment | null>(null);
  protected readonly rescheduling = signal<Appointment | null>(null);
  protected readonly slots = signal<string[]>([]);
  protected readonly slotsLoading = signal(false);
  protected readonly slotsLoaded = signal(false);
  protected readonly notes = signal<Note[]>([]);
  protected readonly preVisitIntake = signal<PreVisitIntake | null>(null);
  protected readonly prescriptions = signal<Prescription[]>([]);
  protected readonly referrals = signal<Referral[]>([]);
  protected readonly preventiveCareItems = signal<PreventiveCareItem[]>([]);
  protected readonly labOrders = signal<LabOrder[]>([]);
  protected readonly followUpTasks = signal<FollowUpTask[]>([]);
  protected readonly visitSummary = signal<VisitSummary | null>(null);
  protected readonly medicalHistory = signal<PatientMedicalHistory | null>(null);
  protected readonly medicalHistoryLoading = signal(false);
  protected readonly medicalHistoryError = signal('');
  protected readonly history = signal<RescheduleHistory[]>([]);
  protected readonly activity = signal<AppointmentActivity[]>([]);
  protected readonly activityLoading = signal(false);
  protected readonly activityError = signal('');
  protected readonly historyLoading = signal(false);
  protected readonly historyError = signal('');
  protected readonly requests = signal<RescheduleRequest[]>([]);
  protected readonly requestsLoading = signal(false);
  protected readonly requestsError = signal('');
  protected readonly review = signal<DoctorReview | null>(null);
  protected readonly reviewLoading = signal(false);
  protected readonly reviewSubmitting = signal(false);
  protected readonly reviewError = signal('');
  protected readonly loading = signal(true);
  protected readonly waitingRoom = signal<Appointment[]>([]);
  protected readonly clock = signal(Date.now());
  protected readonly detailsLoading = signal(false);
  protected readonly detailsReady = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected readonly localTimeZone = localTimeZone;
  protected readonly formatLocalSlot = formatLocalSlot;
  private slotRequest = 0;
  private detailsRequest = 0;
  private medicalHistoryRequest = 0;
  private historyRequest = 0;
  private activityRequest = 0;
  private requestsRequest = 0;
  private reviewRequest = 0;
  private checkInTimer: ReturnType<typeof setInterval> | undefined;
  protected rescheduleDate = '';
  protected rescheduleStartsAt = '';
  protected note = '';
  protected prescription = { medication: '', dosage: '', instructions: '' };
  protected referralDraft = { receivingDoctorId: null as number | null, reason: '' };
  protected preventiveCareDraft = { category: 'SCREENING' as PreventiveCareCategory, title: '', dueDate: '' };
  protected labOrderDraft = { testName: '', instructions: '' };
  protected labResultDrafts: Record<number, string> = {};
  protected labResultFollowUpMessages: Record<number, string> = {};
  protected followUpTaskDraft = { title: '', description: '', dueDate: '' };
  protected visitSummaryText = '';
  protected followUpInstructions = '';
  protected followUpDate = '';
  protected reviewRating = 5;
  protected reviewComment = '';
  protected preVisitIntakeDraft = { visitReason: '', recentUpdates: '', accessibilityNeeds: '' };

  ngOnInit(): void {
    this.checkInTimer = setInterval(() => this.clock.set(Date.now()), 30_000);
    void this.initialize();
  }
  ngOnDestroy(): void {
    if (this.checkInTimer !== undefined) clearInterval(this.checkInTimer);
  }
  private async initialize(): Promise<void> {
    await this.load();
    const rawId = this.route.snapshot.queryParamMap.get('appointmentId');
    if (rawId === null || this.error()) return;
    const id = Number(rawId);
    const appointment = Number.isSafeInteger(id) && id > 0 && /^\d+$/.test(rawId)
      ? this.appointments().find(item => item.id === id) : undefined;
    if (!appointment || this.auth.account()?.role === 'ADMIN') {
      this.error.set('The requested appointment is not available.');
      return;
    }
    await this.open(appointment);
  }
  protected doctorName(id: number): string { return this.doctors().find(d => d.id === id)?.name ?? `Doctor #${id}`; }
  protected statusLabel(status: AppointmentStatus): string {
    return status === 'IN_PROGRESS' ? 'In progress' : status === 'NO_SHOW' ? 'No-show' : status;
  }
  protected canCheckIn(appointment: Appointment): boolean {
    const startsAt = new Date(appointment.startsAt).getTime();
    const now = this.clock();
    const windowMs = 30 * 60 * 1000;
    return !appointment.checkedInAt
      && (appointment.status === 'SCHEDULED' || appointment.status === 'CONFIRMED')
      && Number.isFinite(startsAt) && startsAt - windowMs <= now && startsAt + windowMs >= now;
  }
  protected visibleAppointments(): Appointment[] {
    if (this.invalidDateRange()) return [];
    return this.appointments().filter(appointment => {
      const date = localDate(new Date(appointment.startsAt));
      return (!this.statusFilter || appointment.status === this.statusFilter)
        && (!this.fromDate || date >= this.fromDate)
        && (!this.throughDate || date <= this.throughDate);
    });
  }
  protected displayedCount(): number {
    return this.viewMode === 'calendar' && this.auth.account()?.role === 'DOCTOR'
      ? this.calendarDates().reduce((count, date) => count + this.calendarAppointments(date).length, 0)
      : this.visibleAppointments().length;
  }
  protected invalidDateRange(): boolean {
    return Boolean(this.fromDate && this.throughDate && this.fromDate > this.throughDate);
  }
  protected hasFilters(): boolean {
    return Boolean(this.statusFilter || this.fromDate || this.throughDate);
  }
  protected clearFilters(): void {
    this.statusFilter = '';
    this.fromDate = '';
    this.throughDate = '';
  }
  protected setViewMode(mode: 'list' | 'calendar'): void {
    this.viewMode = mode;
    if (mode === 'calendar' && !this.calendarDate) this.calendarDate = this.todayInDoctorTimezone();
  }
  protected calendarTimezone(): string {
    const doctorId = this.auth.account()?.role === 'DOCTOR'
      ? this.auth.account()?.id
      : this.appointments()[0]?.doctorId;
    return this.doctors().find(doctor => doctor.id === doctorId)?.timezone ?? localTimeZone();
  }
  protected todayInDoctorTimezone(): string {
    return dateInTimezone(new Date(), this.calendarTimezone());
  }
  protected calendarDates(): string[] {
    const anchor = this.calendarDate || this.todayInDoctorTimezone();
    const [year, month, day] = anchor.split('-').map(Number);
    const date = new Date(Date.UTC(year, month - 1, day));
    if (this.calendarMode === 'week') {
      const mondayOffset = (date.getUTCDay() + 6) % 7;
      date.setUTCDate(date.getUTCDate() - mondayOffset);
    }
    const count = this.calendarMode === 'week' ? 7 : 1;
    return Array.from({ length: count }, (_, index) => {
      const current = new Date(date);
      current.setUTCDate(current.getUTCDate() + index);
      return current.toISOString().slice(0, 10);
    });
  }
  protected calendarAppointments(date: string): Appointment[] {
    return this.appointments()
      .filter(appointment => dateInTimezone(new Date(appointment.startsAt), this.calendarTimezone()) === date
        && (!this.statusFilter || appointment.status === this.statusFilter))
      .sort((a, b) => a.startsAt.localeCompare(b.startsAt));
  }
  protected calendarDateLabel(date: string): string {
    const [year, month, day] = date.split('-').map(Number);
    return new Intl.DateTimeFormat('en-US', { weekday: 'short', month: 'short', day: 'numeric', timeZone: 'UTC' })
      .format(new Date(Date.UTC(year, month - 1, day, 12)));
  }
  protected calendarHeading(): string {
    const dates = this.calendarDates();
    return dates.length === 1 ? this.calendarDateLabel(dates[0])
      : `${this.calendarDateLabel(dates[0])} – ${this.calendarDateLabel(dates[dates.length - 1])}`;
  }
  protected shiftCalendar(direction: number): void {
    const [year, month, day] = (this.calendarDate || this.todayInDoctorTimezone()).split('-').map(Number);
    const date = new Date(Date.UTC(year, month - 1, day));
    date.setUTCDate(date.getUTCDate() + direction * (this.calendarMode === 'week' ? 7 : 1));
    this.calendarDate = date.toISOString().slice(0, 10);
  }
  protected goToToday(): void {
    this.calendarDate = this.todayInDoctorTimezone();
  }
  protected calendarEventLabel(appointment: Appointment): string {
    return `${formatLocalSlot(appointment.startsAt, this.calendarTimezone())}; patient ${appointment.patientId}; ${appointment.status}. Open details.`;
  }
  protected close(): void {
    this.detailsRequest++;
    this.historyRequest++;
    this.activityRequest++;
    this.requestsRequest++;
    this.reviewRequest++;
    this.medicalHistoryRequest++;
    this.selected.set(null);
    this.detailsReady.set(false);
    this.detailsLoading.set(false);
    this.historyLoading.set(false);
    this.activityLoading.set(false);
    this.requestsLoading.set(false);
    this.review.set(null);
    this.reviewLoading.set(false);
    this.reviewSubmitting.set(false);
    this.reviewError.set('');
    this.medicalHistory.set(null);
    this.medicalHistoryLoading.set(false);
    this.medicalHistoryError.set('');
    this.note = '';
    this.prescription = { medication: '', dosage: '', instructions: '' };
    this.referrals.set([]);
    this.preventiveCareItems.set([]);
    this.referralDraft = { receivingDoctorId: null, reason: '' };
    this.preventiveCareDraft = { category: 'SCREENING', title: '', dueDate: '' };
    this.labOrders.set([]);
    this.labOrderDraft = { testName: '', instructions: '' };
    this.labResultDrafts = {};
    this.followUpTasks.set([]);
    this.followUpTaskDraft = { title: '', description: '', dueDate: '' };
    this.labResultFollowUpMessages = {};
    this.visitSummary.set(null);
    this.visitSummaryText = '';
    this.followUpInstructions = '';
    this.followUpDate = '';
    this.preVisitIntake.set(null);
    this.preVisitIntakeDraft = { visitReason: '', recentUpdates: '', accessibilityNeeds: '' };
    this.reviewRating = 5;
    this.reviewComment = '';
  }
  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      const data = await firstValueFrom(forkJoin({
        appointments: this.api.get<Appointment[]>('/appointments'),
        doctors: this.api.get<Doctor[]>('/doctors'),
        waitingRoom: this.auth.account()?.role === 'DOCTOR'
          ? this.api.get<Appointment[]>('/appointments/waiting-room') : of([] as Appointment[]),
      }));
      this.appointments.set(data.appointments.sort((a, b) => b.startsAt.localeCompare(a.startsAt)));
      this.doctors.set(data.doctors);
      this.waitingRoom.set(data.waitingRoom);
      const selectedId = this.selected()?.id;
      if (selectedId) {
        const selected = data.appointments.find(a => a.id === selectedId);
        if (selected) this.selected.set(selected);
        else this.close();
      }
      const reschedulingId = this.rescheduling()?.id;
      if (reschedulingId && !data.appointments.some(a => a.id === reschedulingId && a.status === this.rescheduling()?.status)) {
        this.closeReschedule();
      }
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.loading.set(false); }
  }
  protected async open(appointment: Appointment): Promise<void> {
    this.closeReschedule();
    const request = ++this.detailsRequest;
    this.reviewRequest++;
    this.medicalHistoryRequest++;
    this.review.set(null);
    this.reviewError.set('');
    this.medicalHistory.set(null);
    this.medicalHistoryLoading.set(false);
    this.medicalHistoryError.set('');
    this.reviewLoading.set(false);
    this.reviewRating = 5;
    this.reviewComment = '';
    this.error.set('');
    this.selected.set(appointment);
    this.detailsReady.set(false);
    this.detailsLoading.set(true);
    this.note = '';
    this.prescription = { medication: '', dosage: '', instructions: '' };
    this.followUpTasks.set([]);
    this.referrals.set([]);
    this.preventiveCareItems.set([]);
    this.referralDraft = { receivingDoctorId: null, reason: '' };
    this.preventiveCareDraft = { category: 'SCREENING', title: '', dueDate: '' };
    this.followUpTaskDraft = { title: '', description: '', dueDate: '' };
    this.visitSummary.set(null);
    this.visitSummaryText = '';
    this.followUpInstructions = '';
    this.followUpDate = '';
    this.preVisitIntake.set(null);
    this.preVisitIntakeDraft = { visitReason: '', recentUpdates: '', accessibilityNeeds: '' };
    void this.loadHistory(appointment.id);
    void this.loadActivity(appointment.id);
    void this.loadRequests(appointment.id);
    if (this.canViewMedicalHistory(appointment)) void this.loadMedicalHistory(appointment.id);
    if (this.auth.account()?.role === 'PATIENT' && appointment.status === 'COMPLETED') {
      void this.loadReview(appointment.id);
    }
    try {
      const data = await firstValueFrom(forkJoin({
        notes: this.api.get<Note[]>(`/appointments/${appointment.id}/notes`),
        prescriptions: this.api.get<Prescription[]>(`/appointments/${appointment.id}/prescriptions`),
        labOrders: this.api.get<LabOrder[]>(`/appointments/${appointment.id}/lab-orders`),
        followUpTasks: this.api.get<FollowUpTask[]>(`/appointments/${appointment.id}/follow-up-tasks`),
        preVisitIntake: this.api.get<PreVisitIntake | null>(`/appointments/${appointment.id}/pre-visit-intake`),
        referrals: this.api.get<Referral[]>(`/appointments/${appointment.id}/referrals`),
        preventiveCareItems: this.api.get<PreventiveCareItem[]>(`/appointments/${appointment.id}/preventive-care`),
        visitSummary: appointment.status === 'COMPLETED'
          ? this.api.get<VisitSummary | null>(`/appointments/${appointment.id}/visit-summary`) : of(null),
      }));
      if (request === this.detailsRequest) {
        this.notes.set(data.notes);
        this.prescriptions.set(data.prescriptions);
        this.referrals.set(data.referrals);
        this.preventiveCareItems.set(data.preventiveCareItems);
        this.labOrders.set(data.labOrders);
        this.followUpTasks.set(data.followUpTasks);
        this.preVisitIntake.set(data.preVisitIntake);
        this.preVisitIntakeDraft = {
          visitReason: data.preVisitIntake?.visitReason ?? '',
          recentUpdates: data.preVisitIntake?.recentUpdates ?? '',
          accessibilityNeeds: data.preVisitIntake?.accessibilityNeeds ?? '',
        };
        this.labResultDrafts = Object.fromEntries(
          data.labOrders.map(order => [order.id, order.result ?? '']),
        );
        this.labResultFollowUpMessages = {};
        this.visitSummary.set(data.visitSummary);
        this.visitSummaryText = data.visitSummary?.summary ?? '';
        this.followUpInstructions = data.visitSummary?.followUpInstructions ?? '';
        this.followUpDate = data.visitSummary?.followUpDate ?? '';
        this.detailsReady.set(true);
      }
    } catch (error: unknown) {
      if (request === this.detailsRequest) this.error.set(errorMessage(error));
    } finally {
      if (request === this.detailsRequest) this.detailsLoading.set(false);
    }
  }
  protected canViewMedicalHistory(appointment: Appointment): boolean {
    return this.auth.account()?.role === 'DOCTOR'
      && (appointment.status === 'SCHEDULED' || appointment.status === 'CONFIRMED')
      && new Date(appointment.startsAt).getTime() > Date.now();
  }
  protected canCreateReferral(appointment: Appointment): boolean {
    return this.auth.account()?.role === 'DOCTOR'
      && (appointment.status === 'CONFIRMED' || appointment.status === 'IN_PROGRESS'
        || appointment.status === 'COMPLETED');
  }
  protected referralStatusLabel(status: ReferralStatus): string {
    return status === 'REQUESTED' ? 'Requested'
      : status === 'ACCEPTED' ? 'Accepted'
        : status === 'DECLINED' ? 'Declined'
          : status === 'SCHEDULED' ? 'Scheduled' : 'Completed';
  }
  protected async createReferral(appointment: Appointment): Promise<void> {
    if (this.busy() || this.referralDraft.receivingDoctorId === null) return;
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.post<Referral>(
        `/appointments/${appointment.id}/referrals`,
        this.referralDraft,
      ));
      await this.open(appointment);
      this.success.set('Specialist referral created and sent to the receiving doctor.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected canCreatePreventiveCare(appointment: Appointment): boolean {
    return this.auth.account()?.role === 'DOCTOR'
      && (appointment.status === 'CONFIRMED' || appointment.status === 'IN_PROGRESS'
        || appointment.status === 'COMPLETED');
  }
  protected preventiveCareCategoryLabel(category: PreventiveCareCategory): string {
    return category === 'SCREENING' ? 'Screening'
      : category === 'VACCINATION' ? 'Vaccination' : 'Other';
  }
  protected preventiveCareStatusLabel(status: PreventiveCareStatus): string {
    return status === 'DUE' ? 'Due'
      : status === 'SCHEDULED' ? 'Scheduled'
        : status === 'COMPLETED' ? 'Completed' : 'Declined';
  }
  protected async createPreventiveCare(appointment: Appointment): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.post<PreventiveCareItem>(
        `/appointments/${appointment.id}/preventive-care`, this.preventiveCareDraft,
      ));
      await this.open(appointment);
      this.success.set('Preventive-care item added. The patient has been notified.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected canEditPreVisitIntake(appointment: Appointment): boolean {
    return this.auth.account()?.role === 'PATIENT'
      && (appointment.status === 'SCHEDULED' || appointment.status === 'CONFIRMED')
      && new Date(appointment.startsAt).getTime() > this.clock();
  }
  protected async savePreVisitIntake(appointment: Appointment): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      const intake = await firstValueFrom(this.api.put<PreVisitIntake>(
        `/appointments/${appointment.id}/pre-visit-intake`, this.preVisitIntakeDraft,
      ));
      this.preVisitIntake.set(intake);
      this.preVisitIntakeDraft = {
        visitReason: intake.visitReason,
        recentUpdates: intake.recentUpdates ?? '',
        accessibilityNeeds: intake.accessibilityNeeds ?? '',
      };
      this.success.set('Pre-visit intake saved.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected async loadMedicalHistory(appointmentId: number): Promise<void> {
    const request = ++this.medicalHistoryRequest;
    this.medicalHistory.set(null);
    this.medicalHistoryError.set('');
    this.medicalHistoryLoading.set(true);
    try {
      const history = await firstValueFrom(
        this.api.get<PatientMedicalHistory>(`/appointments/${appointmentId}/medical-history`),
      );
      if (request === this.medicalHistoryRequest) this.medicalHistory.set(history);
    } catch (error: unknown) {
      if (request === this.medicalHistoryRequest) this.medicalHistoryError.set(errorMessage(error));
    } finally {
      if (request === this.medicalHistoryRequest) this.medicalHistoryLoading.set(false);
    }
  }
  protected async loadReview(appointmentId: number): Promise<void> {
    const request = ++this.reviewRequest;
    this.review.set(null);
    this.reviewError.set('');
    this.reviewLoading.set(true);
    try {
      const review = await firstValueFrom(this.api.get<DoctorReview | null>(`/appointments/${appointmentId}/review`));
      if (request === this.reviewRequest) this.review.set(review);
    } catch (error: unknown) {
      if (request === this.reviewRequest) this.reviewError.set(errorMessage(error));
    } finally {
      if (request === this.reviewRequest) this.reviewLoading.set(false);
    }
  }
  protected async submitReview(appointment: Appointment): Promise<void> {
    if (this.reviewSubmitting()) return;
    this.reviewSubmitting.set(true);
    this.reviewError.set('');
    try {
      const review = await firstValueFrom(this.api.post<DoctorReview>(`/appointments/${appointment.id}/review`, {
        rating: this.reviewRating,
        comment: this.reviewComment.trim() || null,
      }));
      if (this.selected()?.id === appointment.id) this.review.set(review);
    } catch (error: unknown) {
      if (this.selected()?.id === appointment.id) this.reviewError.set(errorMessage(error));
    } finally {
      this.reviewSubmitting.set(false);
    }
  }
  protected async loadHistory(appointmentId: number): Promise<void> {
    const request = ++this.historyRequest;
    this.history.set([]);
    this.historyError.set('');
    this.historyLoading.set(true);
    try {
      const history = await firstValueFrom(this.api.get<RescheduleHistory[]>(`/appointments/${appointmentId}/reschedule-history`));
      if (request === this.historyRequest) this.history.set(history);
    } catch (error: unknown) {
      if (request === this.historyRequest) this.historyError.set(errorMessage(error));
    } finally {
      if (request === this.historyRequest) this.historyLoading.set(false);
    }
  }
  protected activityLabel(action: string): string {
    const labels: Record<string, string> = {
      APPOINTMENT_BOOKED: 'Appointment booked',
      APPOINTMENT_CONFIRMED: 'Appointment confirmed',
      APPOINTMENT_CHECKED_IN: 'Patient checked in',
      APPOINTMENT_IN_PROGRESS: 'Visit started',
      APPOINTMENT_CANCELLED: 'Appointment cancelled',
      APPOINTMENT_COMPLETED: 'Appointment completed',
      APPOINTMENT_NO_SHOW: 'Marked as no-show',
      VISIT_SUMMARY_CREATED: 'Visit summary published',
      VISIT_SUMMARY_UPDATED: 'Visit summary updated',
      LAB_ORDER_CREATED: 'Lab test ordered',
      LAB_RESULT_PUBLISHED: 'Lab result published',
      LAB_RESULT_UPDATED: 'Lab result updated',
      FOLLOW_UP_TASK_CREATED: 'Follow-up task added',
      FOLLOW_UP_TASK_COMPLETED: 'Follow-up task completed',
      FOLLOW_UP_TASK_HELP_REQUESTED: 'Help requested for a follow-up task',
      FOLLOW_UP_TASK_REOPENED: 'Follow-up task reopened',
      APPOINTMENT_RESCHEDULED: 'Appointment rescheduled',
      RESCHEDULE_REQUESTED: 'Reschedule requested',
      RESCHEDULE_REQUEST_ACCEPTED: 'Reschedule request accepted',
      RESCHEDULE_REQUEST_DECLINED: 'Reschedule request declined',
      RESCHEDULE_REQUEST_WITHDRAWN: 'Reschedule request withdrawn',
      RESCHEDULE_REQUEST_CLOSED: 'Reschedule request closed',
    };
    return labels[action] ?? action;
  }
  protected taskStatusLabel(status: FollowUpTaskStatus): string {
    return status === 'COMPLETED' ? 'Completed' : status === 'NEEDS_HELP' ? 'Help requested' : 'Open';
  }
  protected async loadActivity(appointmentId: number): Promise<void> {
    const request = ++this.activityRequest;
    this.activity.set([]);
    this.activityError.set('');
    this.activityLoading.set(true);
    try {
      const activity = await firstValueFrom(
        this.api.get<AppointmentActivity[]>(`/appointments/${appointmentId}/activity`),
      );
      if (request === this.activityRequest) this.activity.set(activity);
    } catch (error: unknown) {
      if (request === this.activityRequest) this.activityError.set(errorMessage(error));
    } finally {
      if (request === this.activityRequest) this.activityLoading.set(false);
    }
  }
  protected hasPendingRequest(): boolean { return this.requests().some(request => request.status === 'PENDING'); }
  protected async loadRequests(appointmentId: number): Promise<void> {
    const request = ++this.requestsRequest;
    this.requests.set([]);
    this.requestsError.set('');
    this.requestsLoading.set(true);
    try {
      const requests = await firstValueFrom(this.api.get<RescheduleRequest[]>(`/appointments/${appointmentId}/reschedule-requests`));
      if (request === this.requestsRequest) this.requests.set(requests);
    } catch (error: unknown) {
      if (request === this.requestsRequest) this.requestsError.set(errorMessage(error));
    } finally {
      if (request === this.requestsRequest) this.requestsLoading.set(false);
    }
  }
  protected startReschedule(appointment: Appointment): void {
    this.close();
    this.error.set('');
    this.success.set('');
    this.rescheduling.set(appointment);
    this.rescheduleDate = localDate(new Date());
    void this.loadRescheduleSlots();
  }
  protected closeReschedule(): void {
    this.slotRequest++;
    this.rescheduling.set(null);
    this.slots.set([]);
    this.slotsLoading.set(false);
    this.slotsLoaded.set(false);
    this.rescheduleStartsAt = '';
  }
  protected async loadRescheduleSlots(preserveError = false): Promise<void> {
    const request = ++this.slotRequest;
    const appointment = this.rescheduling();
    const date = this.rescheduleDate;
    this.rescheduleStartsAt = '';
    this.slots.set([]);
    this.slotsLoaded.set(false);
    if (!preserveError) this.error.set('');
    if (!appointment || !date) { this.slotsLoading.set(false); return; }
    this.slotsLoading.set(true);
    try {
      const doctor = this.doctors().find(item => item.id === appointment.doctorId);
      if (!doctor) throw new Error('Doctor details are unavailable. Refresh appointments and try again.');
      const slots = await firstValueFrom(localSlots(this.api, appointment.doctorId, date, doctor.timezone));
      if (request === this.slotRequest) {
        this.slots.set(slots);
        this.slotsLoaded.set(true);
      }
    } catch (error: unknown) {
      if (request === this.slotRequest) this.error.set(error instanceof RangeError ? 'Please choose a valid local date.' : errorMessage(error));
    } finally {
      if (request === this.slotRequest) this.slotsLoading.set(false);
    }
  }
  protected async reschedule(): Promise<void> {
    const appointment = this.rescheduling();
    this.error.set('');
    this.success.set('');
    if (!appointment || !this.slots().includes(this.rescheduleStartsAt)
        || new Date(this.rescheduleStartsAt).getTime() <= Date.now()) {
      this.error.set('Choose an available future slot.');
      return;
    }
    this.busy.set(true);
    try {
      if (appointment.status === 'CONFIRMED') {
        await firstValueFrom(this.api.post<RescheduleRequest>(`/appointments/${appointment.id}/reschedule-requests`,
          { startsAt: this.rescheduleStartsAt }));
        this.closeReschedule();
        await this.open(appointment);
        this.success.set('Request sent. Your appointment stays unchanged unless your doctor accepts.');
      } else {
        const updated = await firstValueFrom(this.api.patch<Appointment>(`/appointments/${appointment.id}/reschedule`,
          { startsAt: this.rescheduleStartsAt }));
        this.appointments.update(items => items.map(item => item.id === updated.id ? updated : item)
          .sort((a, b) => b.startsAt.localeCompare(a.startsAt)));
        this.closeReschedule();
        this.success.set('Appointment rescheduled. Your doctor has been notified.');
      }
    } catch (error: unknown) {
      this.error.set(error instanceof HttpErrorResponse && error.status === 409
        ? appointment.status === 'CONFIRMED'
          ? 'The slot or appointment changed, or a request is already pending. Review requests or choose another slot.'
          : 'The slot or appointment has changed. Choose another slot or refresh appointments.'
        : errorMessage(error));
      await this.loadRescheduleSlots(true);
    } finally { this.busy.set(false); }
  }
  protected async decideRequest(appointment: Appointment, request: RescheduleRequest,
                                action: 'accept' | 'decline' | 'withdraw'): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      const updated = await firstValueFrom(this.api.post<RescheduleRequest>(
        `/appointments/${appointment.id}/reschedule-requests/${request.id}/${action}`, {}));
      if (this.selected()?.id === appointment.id) {
        this.requests.update(items => items.map(item => item.id === updated.id ? updated : item));
      }
      if (updated.status === 'ACCEPTED') {
        this.appointments.update(items => items.map(item => item.id === appointment.id
          ? { ...item, startsAt: updated.proposedStartsAt } : item).sort((a, b) => b.startsAt.localeCompare(a.startsAt)));
        if (this.selected()?.id === appointment.id) {
          this.selected.update(item => item ? { ...item, startsAt: updated.proposedStartsAt } : item);
          void this.loadHistory(appointment.id);
        }
      }
      this.success.set(action === 'accept' ? 'Request accepted and appointment rescheduled.'
        : action === 'decline' ? 'Request declined.' : 'Request withdrawn.');
    } catch (error: unknown) {
      this.error.set(error instanceof HttpErrorResponse && error.status === 409
        ? 'The request or proposed slot has changed. Refresh appointments, or decline or withdraw the pending request.'
        : errorMessage(error));
      if (this.selected()?.id === appointment.id) await this.loadRequests(appointment.id);
    } finally { this.busy.set(false); }
  }
  protected async checkIn(appointment: Appointment): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      const updated = await firstValueFrom(this.api.post<Appointment>(
        `/appointments/${appointment.id}/check-in`, {}));
      this.appointments.update(items => items.map(item => item.id === updated.id ? updated : item));
      if (this.selected()?.id === updated.id) this.selected.set(updated);
      this.success.set('You are checked in. Your doctor has been notified.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected async changeStatus(appointment: Appointment, status: AppointmentStatus): Promise<void> {
    if (status === 'CANCELLED' && !window.confirm('Cancel this demo appointment?')) return;
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.patch<Appointment>(`/appointments/${appointment.id}/status`, { status }));
      await this.load();
      if (this.selected()?.id === appointment.id) await this.loadRequests(appointment.id);
      this.success.set(status === 'IN_PROGRESS' ? 'Visit started.'
        : status === 'NO_SHOW' ? 'Appointment marked as no-show.' : `Appointment ${status.toLowerCase()}.`);
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected canMarkNoShow(appointment: Appointment): boolean {
    return !appointment.checkedInAt && new Date(appointment.startsAt).getTime() <= this.clock();
  }
  protected async addNote(appointment: Appointment): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.post<Note>(`/appointments/${appointment.id}/notes`, { content: this.note }));
      await this.open(appointment);
      this.success.set('Note added.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected async addPrescription(appointment: Appointment): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.post<Prescription>(`/appointments/${appointment.id}/prescriptions`, this.prescription));
      await this.open(appointment);
      this.success.set('Prescription added.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected async createLabOrder(appointment: Appointment): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.post<LabOrder>(
        `/appointments/${appointment.id}/lab-orders`,
        this.labOrderDraft,
      ));
      await this.open(appointment);
      this.success.set('Lab test order added.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected async createFollowUpTask(appointment: Appointment): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.post<FollowUpTask>(
        `/appointments/${appointment.id}/follow-up-tasks`,
        this.followUpTaskDraft,
      ));
      await this.open(appointment);
      this.success.set('Follow-up task added.');
      await this.loadActivity(appointment.id);
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected async changeFollowUpTaskStatus(
    appointment: Appointment, task: FollowUpTask, status: FollowUpTaskStatus,
  ): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.patch<FollowUpTask>(
        `/appointments/${appointment.id}/follow-up-tasks/${task.id}/status`,
        { status },
      ));
      await this.open(appointment);
      this.success.set(status === 'OPEN' ? 'Follow-up task reopened.'
        : status === 'COMPLETED' ? 'Follow-up task marked complete.'
          : 'Your doctor has been notified that you need help.');
      await this.loadActivity(appointment.id);
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected async publishLabResult(appointment: Appointment, order: LabOrder): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.put<LabOrder>(
        `/appointments/${appointment.id}/lab-orders/${order.id}/result`,
        { result: this.labResultDrafts[order.id] ?? '' },
      ));
      await this.open(appointment);
      this.success.set(order.result ? 'Lab result updated.' : 'Lab result published.');
      await this.loadActivity(appointment.id);
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected hasPendingLabFollowUp(order: LabOrder): boolean {
    return order.followUpRequests.some(request => request.status === 'PENDING');
  }
  protected updateLabResultFollowUpMessage(orderId: number, event: Event): void {
    if (event.target instanceof HTMLTextAreaElement) {
      this.labResultFollowUpMessages[orderId] = event.target.value;
    }
  }
  protected async markLabResultReviewed(appointment: Appointment, order: LabOrder): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      const review = await firstValueFrom(this.api.put<{ orderId: number; reviewedAt: string }>(
        `/appointments/${appointment.id}/lab-orders/${order.id}/review`, {},
      ));
      this.labOrders.update(orders => orders.map(item => item.id === order.id
        ? { ...item, patientReviewedAt: review.reviewedAt } : item));
      this.success.set('Lab result marked as reviewed.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected async requestLabResultFollowUp(appointment: Appointment, order: LabOrder): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      const request = await firstValueFrom(this.api.post<LabResultFollowUpRequest>(
        `/appointments/${appointment.id}/lab-orders/${order.id}/follow-up-requests`,
        { message: this.labResultFollowUpMessages[order.id]?.trim() || null },
      ));
      this.labOrders.update(orders => orders.map(item => item.id === order.id
        ? { ...item, followUpRequests: [request, ...item.followUpRequests] } : item));
      this.labResultFollowUpMessages[order.id] = '';
      this.success.set('Your doctor has been asked to follow up on this result.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected async saveVisitSummary(appointment: Appointment): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      const summary = await firstValueFrom(this.api.put<VisitSummary>(
        `/appointments/${appointment.id}/visit-summary`,
        {
          summary: this.visitSummaryText,
          followUpInstructions: this.followUpInstructions,
          followUpDate: this.followUpDate || null,
        },
      ));
      this.visitSummary.set(summary);
      this.success.set('Visit summary saved.');
      await this.loadActivity(appointment.id);
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
}
