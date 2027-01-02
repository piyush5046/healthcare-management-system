import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { firstValueFrom, forkJoin } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import {
  DoctorRefillRequest,
  MedicationDoseEvent,
  MedicationReconciliationDecision,
  MedicationReconciliationEvent,
  MedicationReconciliationPatientStatus,
  PatientPrescription,
  RefillRequestStatus,
} from '../core/models';

@Component({
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    <div class="page-heading"><div><div class="eyebrow">MEDICATIONS & REFILLS</div><h1>{{ auth.account()?.role === 'DOCTOR' ? 'Medication activity' : 'My medications' }}</h1><p>{{ auth.account()?.role === 'DOCTOR' ? 'Review patient-reported dose activity and synthetic refill requests.' : 'Review prescriptions from your visits and request a refill for clinician review.' }}</p></div><button class="button secondary" type="button" (click)="load()" [disabled]="loading()">Refresh</button></div>
    <div class="notice warning">Demo only. Dose entries are self-reported; they do not provide reminders, dosing advice, or prescription changes. Follow your clinician's instructions.</div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    @if (loading()) { <div class="loading">Loading medication records…</div> }
    @else if (auth.account()?.role === 'PATIENT') {
      <section class="card"><div class="card-header"><div><div class="eyebrow">PRESCRIPTION HISTORY</div><h2>Medications</h2></div><span class="count-pill">{{ prescriptions().length }}</span></div>
        @if (prescriptions().length === 0) { <div class="empty"><strong>No prescriptions yet</strong><p>Prescriptions shared after your visits will appear here.</p><a class="text-link" routerLink="/appointments">View appointments →</a></div> }
        @for (prescription of prescriptions(); track prescription.prescriptionId) {
          <article class="detail-item"><div class="card-header"><div><strong>{{ prescription.medication }}</strong><small>{{ prescription.dosage }} · {{ prescription.doctorName }} · Appointment #{{ prescription.appointmentId }}</small></div>
            @if (prescription.canRequestRefill) { <button class="button secondary" type="button" (click)="requestRefill(prescription)" [disabled]="busy()">Request refill review</button> }
            @else if (pending(prescription)) { <span class="badge scheduled">Pending review</span> }
          </div><p class="preserve-lines">{{ prescription.instructions }}</p>
          <div class="actions"><button class="button secondary" type="button" (click)="recordDose(prescription, 'TAKEN')" [disabled]="busy()">Log dose taken</button><button class="button subtle" type="button" (click)="recordDose(prescription, 'MISSED')" [disabled]="busy()">Log dose missed</button></div>
          <div class="detail-section"><strong>Medication status check-in</strong>
            @if (latestReconciliation(prescription.prescriptionId); as report) {
              <p>You reported: {{ patientStatusLabel(report.patientStatus) }} · {{ report.reportedAt | date:'medium' }}</p>
              @if (report.patientNote) { <p class="preserve-lines"><strong>Your note:</strong> {{ report.patientNote }}</p> }
              @if (report.reviewedAt) {
                <p><strong>Clinician confirmation:</strong> {{ decisionLabel(report.clinicianDecision) }}</p>
                @if (report.clinicianNote) { <p class="preserve-lines"><strong>Clinician note:</strong> {{ report.clinicianNote }}</p> }
              } @else { <span class="badge scheduled">Awaiting clinician review</span> }
            }
            @if (!hasPendingReconciliation(prescription.prescriptionId)) {
              <label>Optional details<textarea [name]="'reconciliationNote-' + prescription.prescriptionId" maxlength="500" rows="2" [(ngModel)]="reconciliationNotes[prescription.prescriptionId]" placeholder="Add context for your clinician"></textarea></label>
              <div class="actions"><button class="button secondary" type="button" (click)="reportMedicationStatus(prescription, 'TAKING')" [disabled]="busy()">Still taking</button><button class="button subtle" type="button" (click)="reportMedicationStatus(prescription, 'STOPPED')" [disabled]="busy()">Stopped</button><button class="button subtle" type="button" (click)="reportMedicationStatus(prescription, 'UNSURE')" [disabled]="busy()">Unsure</button></div>
            }
          </div>
          @if (prescription.refillRequests.length > 0) { <div class="detail-section"><strong>Request history</strong>
            @for (request of prescription.refillRequests; track request.id) {
              <div class="list-row"><div class="row-main"><strong>{{ statusLabel(request.status) }}</strong><small>Requested {{ request.requestedAt | date:'medium' }}</small>@if (request.patientNote) { <small>Your note: {{ request.patientNote }}</small> }@if (request.doctorNote) { <small>Doctor note: {{ request.doctorNote }}</small> }</div><span class="badge" [class]="request.status.toLowerCase()">{{ statusLabel(request.status) }}</span></div>
            }
          </div> }
          </article>
        }
      </section>
      <section class="card"><div class="card-header"><div><div class="eyebrow">SELF-REPORTED HISTORY</div><h2>Dose activity</h2></div><span class="count-pill">{{ doseEvents().length }}</span></div>
        @if (doseEvents().length === 0) { <div class="empty"><strong>No dose entries yet</strong><p>Use a medication's log buttons to record a taken or missed dose.</p></div> }
        @for (event of doseEvents(); track event.id) {
          <div class="list-row"><div class="row-main"><strong>{{ event.medication }} · {{ event.status === 'TAKEN' ? 'Taken' : 'Missed' }}</strong><small>Logged {{ event.loggedAt | date:'medium' }} · Appointment #{{ event.appointmentId }}</small>
            @if (event.reviewedAt) { <small>Clinician reviewed {{ event.reviewedAt | date:'medium' }}</small><p class="preserve-lines"><strong>Clinician follow-up:</strong> {{ event.reviewNote }}</p> }
          </div><span class="badge" [class]="event.status.toLowerCase()">{{ event.status === 'TAKEN' ? 'Taken' : 'Missed' }}</span></div>
        }
      </section>
    } @else if (auth.account()?.role === 'DOCTOR') {
      <section class="card"><div class="card-header"><div><div class="eyebrow">NEEDS YOUR REVIEW</div><h2>Pending requests</h2></div><span class="count-pill">{{ requests().length }}</span></div>
        @if (requests().length === 0) { <div class="empty"><strong>No pending refill requests</strong><p>New patient requests will appear here.</p></div> }
        @for (request of requests(); track request.id) {
          <article class="detail-item"><div class="card-header"><div><strong>{{ request.medication }}</strong><small>Patient #{{ request.patientId }} · Appointment #{{ request.appointmentId }} · {{ request.requestedAt | date:'medium' }}</small></div><a class="text-link" [routerLink]="['/appointments']" [queryParams]="{ appointmentId: request.appointmentId }">View visit →</a></div>
            <p>{{ request.dosage }} · {{ request.instructions }}</p>
            @if (request.patientNote) { <p class="preserve-lines"><strong>Patient note:</strong> {{ request.patientNote }}</p> }
            <label>Review note<textarea [name]="'reviewNote-' + request.id" maxlength="500" rows="2" [(ngModel)]="reviewNotes[request.id]" placeholder="Optional synthetic review note"></textarea></label>
            <div class="actions"><button class="button secondary" type="button" (click)="review(request, 'APPROVED')" [disabled]="busy()">Approve request</button><button class="button subtle" type="button" (click)="review(request, 'DECLINED')" [disabled]="busy()">Decline request</button></div>
          </article>
        }
      </section>
      <section class="card"><div class="card-header"><div><div class="eyebrow">PATIENT-REPORTED</div><h2>Recent dose activity</h2></div><span class="count-pill">{{ pendingDoseReviews() }} need review</span></div>
        <div class="actions" aria-label="Filter dose reports">
          <button class="button subtle" type="button" [attr.aria-pressed]="doseFilter() === 'ALL'" (click)="doseFilter.set('ALL')">All</button>
          <button class="button subtle" type="button" [attr.aria-pressed]="doseFilter() === 'NEEDS_REVIEW'" (click)="doseFilter.set('NEEDS_REVIEW')">Needs review</button>
          <button class="button subtle" type="button" [attr.aria-pressed]="doseFilter() === 'REVIEWED'" (click)="doseFilter.set('REVIEWED')">Reviewed</button>
        </div>
        @if (filteredDoseEvents().length === 0) { <div class="empty"><strong>{{ doseFilter() === 'NEEDS_REVIEW' ? 'No reports need review' : doseFilter() === 'REVIEWED' ? 'No reviewed reports' : 'No patient dose entries' }}</strong><p>{{ doseFilter() === 'NEEDS_REVIEW' ? 'New patient reports will appear here.' : 'Try another filter to see dose activity.' }}</p></div> }
        @for (event of filteredDoseEvents(); track event.id) {
          <article class="detail-item">
            <div class="card-header"><div><strong>{{ event.medication }}</strong><small>Patient #{{ event.patientId }} · {{ event.dosage }} · {{ event.loggedAt | date:'medium' }}</small></div><span class="badge" [class]="event.status.toLowerCase()">{{ event.status === 'TAKEN' ? 'Taken' : 'Missed' }}</span></div>
            <a class="text-link" [routerLink]="['/appointments']" [queryParams]="{ appointmentId: event.appointmentId }">View visit →</a>
            @if (event.reviewedAt) {
              <div class="detail-section"><strong>Reviewed {{ event.reviewedAt | date:'medium' }}</strong><p class="preserve-lines">{{ event.reviewNote }}</p></div>
            } @else {
              <label>Patient-visible follow-up note<textarea [name]="'doseReview-' + event.id" maxlength="500" rows="2" required [(ngModel)]="doseReviewNotes[event.id]" placeholder="Write a brief follow-up note"></textarea></label>
              <div class="actions"><button class="button secondary" type="button" (click)="reviewDoseEvent(event)" [disabled]="busy() || !(doseReviewNotes[event.id] || '').trim()">Mark reviewed & send note</button></div>
            }
          </article>
        }
      </section>
      <section class="card"><div class="card-header"><div><div class="eyebrow">PATIENT-REPORTED STATUS</div><h2>Medication reconciliation</h2></div><span class="count-pill">{{ pendingReconciliations() }} need review</span></div>
        <div class="actions" aria-label="Filter medication status reports">
          <button class="button subtle" type="button" [attr.aria-pressed]="reconciliationFilter() === 'ALL'" (click)="reconciliationFilter.set('ALL')">All</button>
          <button class="button subtle" type="button" [attr.aria-pressed]="reconciliationFilter() === 'NEEDS_REVIEW'" (click)="reconciliationFilter.set('NEEDS_REVIEW')">Needs review</button>
          <button class="button subtle" type="button" [attr.aria-pressed]="reconciliationFilter() === 'REVIEWED'" (click)="reconciliationFilter.set('REVIEWED')">Reviewed</button>
        </div>
        @if (filteredReconciliations().length === 0) { <div class="empty"><strong>{{ reconciliationFilter() === 'NEEDS_REVIEW' ? 'No status reports need review' : reconciliationFilter() === 'REVIEWED' ? 'No reviewed status reports' : 'No medication status reports' }}</strong><p>Patient check-ins for prescriptions you created will appear here.</p></div> }
        @for (report of filteredReconciliations(); track report.id) {
          <article class="detail-item">
            <div class="card-header"><div><strong>{{ report.medication }}</strong><small>Patient #{{ report.patientId }} · {{ report.dosage }} · {{ report.reportedAt | date:'medium' }}</small></div><span class="badge">{{ patientStatusLabel(report.patientStatus) }}</span></div>
            @if (report.patientNote) { <p class="preserve-lines"><strong>Patient note:</strong> {{ report.patientNote }}</p> }
            <a class="text-link" [routerLink]="['/appointments']" [queryParams]="{ appointmentId: report.appointmentId }">View visit →</a>
            @if (report.reviewedAt) {
              <div class="detail-section"><strong>{{ decisionLabel(report.clinicianDecision) }} · {{ report.reviewedAt | date:'medium' }}</strong>@if (report.clinicianNote) { <p class="preserve-lines">{{ report.clinicianNote }}</p> }</div>
            } @else {
              <label>Clinician note<textarea [name]="'reconciliationReview-' + report.id" maxlength="500" rows="2" [(ngModel)]="reconciliationNotes[report.prescriptionId]" placeholder="Optional confirmation note; required for follow-up"></textarea></label>
              <div class="actions">
                <button class="button secondary" type="button" (click)="reviewReconciliation(report, 'CONFIRMED_CURRENT')" [disabled]="busy()">Confirm current</button>
                <button class="button secondary" type="button" (click)="reviewReconciliation(report, 'CONFIRMED_STOPPED')" [disabled]="busy()">Confirm stopped</button>
                <button class="button subtle" type="button" (click)="reviewReconciliation(report, 'FOLLOW_UP_REQUIRED')" [disabled]="busy() || !(reconciliationNotes[report.prescriptionId] || '').trim()">Needs follow-up</button>
              </div>
            }
          </article>
        }
      </section>
    }
  `,
})
export class MedicationsPage implements OnInit {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(ApiService);
  protected readonly prescriptions = signal<PatientPrescription[]>([]);
  protected readonly requests = signal<DoctorRefillRequest[]>([]);
  protected readonly doseEvents = signal<MedicationDoseEvent[]>([]);
  protected readonly doseFilter = signal<'ALL' | 'NEEDS_REVIEW' | 'REVIEWED'>('NEEDS_REVIEW');
  protected readonly reconciliationEvents = signal<MedicationReconciliationEvent[]>([]);
  protected readonly reconciliationFilter = signal<'ALL' | 'NEEDS_REVIEW' | 'REVIEWED'>('NEEDS_REVIEW');
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected reviewNotes: Record<number, string> = {};
  protected doseReviewNotes: Record<number, string> = {};
  protected reconciliationNotes: Record<number, string> = {};

  ngOnInit(): void { void this.load(); }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      if (this.auth.account()?.role === 'PATIENT') {
        const data = await firstValueFrom(forkJoin({
          prescriptions: this.api.get<PatientPrescription[]>('/patient/medications'),
          doseEvents: this.api.get<MedicationDoseEvent[]>('/patient/medication-dose-events'),
          reconciliations: this.api.get<MedicationReconciliationEvent[]>('/patient/medication-reconciliation-events'),
        }));
        this.prescriptions.set(data.prescriptions);
        this.doseEvents.set(data.doseEvents);
        this.reconciliationEvents.set(data.reconciliations);
      } else if (this.auth.account()?.role === 'DOCTOR') {
        const data = await firstValueFrom(forkJoin({
          requests: this.api.get<DoctorRefillRequest[]>('/doctor/refill-requests'),
          doseEvents: this.api.get<MedicationDoseEvent[]>('/doctor/medication-adherence'),
          reconciliations: this.api.get<MedicationReconciliationEvent[]>('/doctor/medication-reconciliation'),
        }));
        this.requests.set(data.requests);
        this.doseEvents.set(data.doseEvents);
        this.reconciliationEvents.set(data.reconciliations);
      }
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  protected pending(prescription: PatientPrescription): boolean {
    return prescription.refillRequests.some(request => request.status === 'PENDING');
  }

  protected statusLabel(status: RefillRequestStatus): string {
    return status === 'PENDING' ? 'Pending review' : status === 'APPROVED' ? 'Approved' : 'Declined';
  }

  protected pendingDoseReviews(): number {
    return this.doseEvents().filter(event => !event.reviewedAt).length;
  }

  protected filteredDoseEvents(): MedicationDoseEvent[] {
    const filter = this.doseFilter();
    return this.doseEvents().filter(event =>
      filter === 'ALL' || (filter === 'NEEDS_REVIEW' ? !event.reviewedAt : !!event.reviewedAt));
  }

  protected latestReconciliation(prescriptionId: number): MedicationReconciliationEvent | undefined {
    return this.reconciliationEvents().find(event => event.prescriptionId === prescriptionId);
  }

  protected hasPendingReconciliation(prescriptionId: number): boolean {
    const report = this.latestReconciliation(prescriptionId);
    return !!report && !report.reviewedAt;
  }

  protected patientStatusLabel(status: MedicationReconciliationPatientStatus): string {
    return status === 'TAKING' ? 'Still taking' : status === 'STOPPED' ? 'Stopped' : 'Unsure';
  }

  protected decisionLabel(decision: MedicationReconciliationDecision | null): string {
    if (decision === null) return 'Pending clinician review';
    return decision === 'CONFIRMED_CURRENT' ? 'Confirmed current' :
      decision === 'CONFIRMED_STOPPED' ? 'Confirmed stopped' : 'Follow-up required';
  }

  protected pendingReconciliations(): number {
    return this.reconciliationEvents().filter(event => !event.reviewedAt).length;
  }

  protected filteredReconciliations(): MedicationReconciliationEvent[] {
    const filter = this.reconciliationFilter();
    return this.reconciliationEvents().filter(event =>
      filter === 'ALL' || (filter === 'NEEDS_REVIEW' ? !event.reviewedAt : !!event.reviewedAt));
  }

  protected async requestRefill(prescription: PatientPrescription): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.post(
        `/patient/prescriptions/${prescription.prescriptionId}/refill-requests`, {},
      ));
      await this.load();
      this.success.set('Your refill request was sent to the prescribing doctor for review.');
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  protected async recordDose(prescription: PatientPrescription, status: 'TAKEN' | 'MISSED'): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.post(
        `/patient/prescriptions/${prescription.prescriptionId}/dose-events`, { status },
      ));
      await this.load();
      if (!this.error()) {
        this.success.set(`Dose marked ${status.toLowerCase()}. Your prescribing doctor has been notified.`);
      }
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  protected async review(request: DoctorRefillRequest, status: 'APPROVED' | 'DECLINED'): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.patch(
        `/doctor/refill-requests/${request.id}`, { status, note: this.reviewNotes[request.id] ?? '' },
      ));
      await this.load();
      this.success.set(`Refill request ${status.toLowerCase()}.`);
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  protected async reviewDoseEvent(event: MedicationDoseEvent): Promise<void> {
    const note = (this.doseReviewNotes[event.id] ?? '').trim();
    if (!note) {
      this.error.set('Enter a follow-up note before marking this report reviewed.');
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.patch(
        `/doctor/medication-adherence/${event.id}/review`, { note },
      ));
      await this.load();
      if (!this.error()) this.success.set('Dose report reviewed and follow-up sent to the patient.');
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  protected async reportMedicationStatus(
    prescription: PatientPrescription, status: MedicationReconciliationPatientStatus,
  ): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.post(
        `/patient/prescriptions/${prescription.prescriptionId}/reconciliation-events`,
        { status, note: this.reconciliationNotes[prescription.prescriptionId] ?? '' },
      ));
      await this.load();
      if (!this.error()) this.success.set('Your medication status was sent to the prescribing clinician.');
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  protected async reviewReconciliation(
    report: MedicationReconciliationEvent, decision: MedicationReconciliationDecision,
  ): Promise<void> {
    const note = (this.reconciliationNotes[report.prescriptionId] ?? '').trim();
    if (decision === 'FOLLOW_UP_REQUIRED' && !note) {
      this.error.set('Add a note when requesting patient follow-up.');
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.patch(
        `/doctor/medication-reconciliation/${report.id}`, { decision, note },
      ));
      await this.load();
      if (!this.error()) this.success.set('Medication status reviewed and the patient notified.');
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
