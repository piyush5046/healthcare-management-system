import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { PatientMedicalHistory, SharedPatientMedicalHistoryGrant } from '../core/models';

@Component({
  imports: [CommonModule],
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
    this.historyLoading.set(true);
    try {
      this.history.set(await firstValueFrom(
        this.api.get<PatientMedicalHistory>(`/doctors/me/patients/${patientId}/medical-history`),
      ));
    } catch (error: unknown) {
      this.historyError.set(errorMessage(error));
    } finally {
      this.historyLoading.set(false);
    }
  }
}
