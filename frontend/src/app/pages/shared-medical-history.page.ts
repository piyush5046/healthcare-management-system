import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import {
  AllergyReconciliationReport, PatientMedicalHistory, SharedPatientMedicalHistoryGrant,
} from '../core/models';

@Component({
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    <div class="page-heading">
      <div><div class="eyebrow">PATIENT-CONTROLLED SHARING</div><h1>Shared medical histories</h1>
        <p>Patients can revoke or expire access at any time.</p></div>
      <button class="button secondary" type="button" (click)="load()" [disabled]="loading()">Refresh</button>
    </div>
    <div class="notice warning">Only patients with an active, explicit grant appear here. Use synthetic data only.</div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    <section class="card">
      <div class="card-header"><div><div class="eyebrow">ACTIVE PERMISSIONS</div><h2>Patients sharing history</h2></div>
        <span class="count-pill">{{ grants().length }} active</span></div>
      @if (loading()) { <div class="loading">Loading shared patients…</div> }
      @else if (grants().length === 0) {
        <div class="empty"><span class="empty-icon">◉</span><strong>No active shares</strong>
          <p>When a patient grants access, it will appear here.</p></div>
      }
      @for (grant of grants(); track grant.patientId) {
        <div class="list-row">
          <div class="list-avatar">◉</div>
          <div class="row-main"><strong>Patient #{{ grant.patientId }}</strong>
            <small>Access expires {{ grant.expiresAt | date:'medium' }}</small></div>
          <a class="button secondary" [routerLink]="['/doctor/patient-timeline', grant.patientId]">View timeline</a>
          <button class="button subtle" type="button" (click)="viewHistory(grant.patientId)"
                  [disabled]="historyLoading()">View history</button>
        </div>
        @if (selectedPatientId() === grant.patientId) {
          @if (historyLoading()) { <div class="loading">Loading medical history…</div> }
          @else if (historyError()) { <div class="notice error" role="alert">{{ historyError() }}</div> }
          @else if (history(); as details) {
            <div class="detail-section">
              <h3>Patient #{{ grant.patientId }} medical history</h3>
              <div class="detail-item"><strong>Allergies</strong><p>{{ details.allergies || 'None recorded' }}</p></div>
              <div class="detail-item"><strong>Ongoing conditions</strong><p>{{ details.conditions || 'None recorded' }}</p></div>
              <div class="detail-section">
                <h3>Allergy reconciliation</h3>
                <p class="notice warning">Patient reports never change the allergy list. Confirming a report saves the exact list entered below; review it carefully.</p>
                @if (allergyReviewError()) { <div class="notice error" role="alert">{{ allergyReviewError() }}</div> }
                @if (allergyReviewSuccess()) { <div class="notice success" role="status">{{ allergyReviewSuccess() }}</div> }
                <label>Clinician-confirmed allergy list
                  <textarea name="confirmedAllergies" rows="4" maxlength="2000"
                            [ngModel]="allergyListDraft" (ngModelChange)="allergyListDraft = $event"></textarea>
                </label>
                @if (allergyReportsLoading()) { <div class="loading">Loading allergy reports…</div> }
                @else if (allergyReports().length === 0) {
                  <div class="empty"><strong>No allergy reports</strong><p>Patient reports for this doctor will appear here.</p></div>
                }
                @for (report of allergyReports(); track report.id) {
                  <article class="detail-item">
                    <strong>{{ report.allergen }} · {{ report.reportType.toLowerCase() }}</strong>
                    <small>{{ report.reportedAt | date:'medium' }} · Recorded allergy list: {{ report.allergiesAtReport || 'None recorded' }}</small>
                    @if (report.patientDetails) { <p class="preserve-lines"><strong>Patient details:</strong> {{ report.patientDetails }}</p> }
                    @if (report.reviewedAt) {
                      <p><strong>{{ decisionLabel(report.clinicianDecision) }}</strong> · {{ report.reviewedAt | date:'medium' }}</p>
                      @if (report.clinicianNote) { <p class="preserve-lines">{{ report.clinicianNote }}</p> }
                      @if (report.clinicianDecision === 'CONFIRMED') {
                        <p class="preserve-lines"><strong>Confirmed allergy list:</strong> {{ report.clinicianConfirmedAllergies || 'None recorded' }}</p>
                      }
                    } @else {
                      <label>Clinician note <span class="optional">Required for follow-up</span>
                        <textarea [name]="'allergyNote' + report.id" rows="2" maxlength="500"
                                  [(ngModel)]="allergyReviewNotes[report.id]"></textarea>
                      </label>
                      <div class="actions">
                        <button class="button primary" type="button" (click)="reviewAllergyReport(report, 'CONFIRMED')"
                                [disabled]="allergyReviewBusy()">Confirm and save list</button>
                        <button class="button secondary" type="button" (click)="reviewAllergyReport(report, 'NOT_CONFIRMED')"
                                [disabled]="allergyReviewBusy()">Not confirmed</button>
                        <button class="button subtle" type="button" (click)="reviewAllergyReport(report, 'FOLLOW_UP_REQUIRED')"
                                [disabled]="allergyReviewBusy()">Needs follow-up</button>
                      </div>
                    }
                  </article>
                }
              </div>
            </div>
          }
        }
      }
    </section>
  `,
})
export class SharedMedicalHistoryPage implements OnInit {
  private readonly api = inject(ApiService);
  protected readonly grants = signal<SharedPatientMedicalHistoryGrant[]>([]);
  protected readonly loading = signal(true);
  protected readonly historyLoading = signal(false);
  protected readonly selectedPatientId = signal<number | null>(null);
  protected readonly history = signal<PatientMedicalHistory | null>(null);
  protected readonly allergyReports = signal<AllergyReconciliationReport[]>([]);
  protected readonly allergyReportsLoading = signal(false);
  protected readonly allergyReviewBusy = signal(false);
  protected readonly allergyReviewError = signal('');
  protected readonly allergyReviewSuccess = signal('');
  protected allergyListDraft = '';
  protected allergyReviewNotes: Record<number, string> = {};
  protected readonly error = signal('');
  protected readonly historyError = signal('');

  ngOnInit(): void { void this.load(); }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      this.grants.set(await firstValueFrom(
        this.api.get<SharedPatientMedicalHistoryGrant[]>('/doctors/me/patient-history-grants'),
      ));
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  protected async viewHistory(patientId: number): Promise<void> {
    this.selectedPatientId.set(patientId);
    this.history.set(null);
    this.historyError.set('');
    this.allergyReviewError.set('');
    this.allergyReviewSuccess.set('');
    this.allergyReports.set([]);
    this.allergyReportsLoading.set(true);
    this.historyLoading.set(true);
    try {
      const [history, reports] = await Promise.all([
        firstValueFrom(this.api.get<PatientMedicalHistory>(`/doctors/me/patients/${patientId}/medical-history`)),
        firstValueFrom(this.api.get<AllergyReconciliationReport[]>(
          `/doctors/me/patients/${patientId}/allergy-reconciliation`,
        )),
      ]);
      this.history.set(history);
      this.allergyListDraft = history.allergies ?? '';
      this.allergyReports.set(reports);
    } catch (error: unknown) {
      this.historyError.set(errorMessage(error));
    } finally {
      this.historyLoading.set(false);
      this.allergyReportsLoading.set(false);
    }
  }

  protected async reviewAllergyReport(
    report: AllergyReconciliationReport, decision: NonNullable<AllergyReconciliationReport['clinicianDecision']>,
  ): Promise<void> {
    const note = (this.allergyReviewNotes[report.id] ?? '').trim();
    if (decision === 'FOLLOW_UP_REQUIRED' && !note) {
      this.allergyReviewError.set('Enter a clinician note when requesting follow-up.');
      return;
    }
    this.allergyReviewBusy.set(true);
    this.allergyReviewError.set('');
    this.allergyReviewSuccess.set('');
    try {
      const reviewed = await firstValueFrom(this.api.patch<AllergyReconciliationReport>(
        `/doctors/me/allergy-reconciliation/${report.id}`,
        {
          decision,
          note,
          ...(decision === 'CONFIRMED' ? {
            expectedAllergies: this.history()?.allergies ?? '',
            updatedAllergies: this.allergyListDraft,
          } : {}),
        },
      ));
      this.allergyReports.update(reports => reports.map(item => item.id === reviewed.id ? reviewed : item));
      if (decision === 'CONFIRMED') {
        this.allergyListDraft = reviewed.clinicianConfirmedAllergies ?? '';
        this.history.update(current => current
          ? { ...current, allergies: reviewed.clinicianConfirmedAllergies }
          : current);
      }
      this.allergyReviewSuccess.set('Allergy report reviewed and the patient notified.');
    } catch (error: unknown) {
      this.allergyReviewError.set(errorMessage(error));
    } finally {
      this.allergyReviewBusy.set(false);
    }
  }

  protected decisionLabel(decision: AllergyReconciliationReport['clinicianDecision']): string {
    if (decision === null) return 'Reviewed';
    return decision === 'CONFIRMED' ? 'Confirmed' :
      decision === 'NOT_CONFIRMED' ? 'Not confirmed' : 'Follow-up required';
  }
}
