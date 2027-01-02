import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { DoctorRefillRequest, PatientPrescription, RefillRequestStatus } from '../core/models';

@Component({
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    <div class="page-heading"><div><div class="eyebrow">MEDICATIONS & REFILLS</div><h1>{{ auth.account()?.role === 'DOCTOR' ? 'Refill requests' : 'My medications' }}</h1><p>{{ auth.account()?.role === 'DOCTOR' ? 'Review synthetic refill requests from your patients.' : 'Review prescriptions from your visits and request a refill for clinician review.' }}</p></div><button class="button secondary" type="button" (click)="load()" [disabled]="loading()">Refresh</button></div>
    <div class="notice warning">Demo only. Refill requests do not create or renew a prescription and are not medical advice.</div>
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
          @if (prescription.refillRequests.length > 0) { <div class="detail-section"><strong>Request history</strong>
            @for (request of prescription.refillRequests; track request.id) {
              <div class="list-row"><div class="row-main"><strong>{{ statusLabel(request.status) }}</strong><small>Requested {{ request.requestedAt | date:'medium' }}</small>@if (request.patientNote) { <small>Your note: {{ request.patientNote }}</small> }@if (request.doctorNote) { <small>Doctor note: {{ request.doctorNote }}</small> }</div><span class="badge" [class]="request.status.toLowerCase()">{{ statusLabel(request.status) }}</span></div>
            }
          </div> }
          </article>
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
    }
  `,
})
export class MedicationsPage implements OnInit {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(ApiService);
  protected readonly prescriptions = signal<PatientPrescription[]>([]);
  protected readonly requests = signal<DoctorRefillRequest[]>([]);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected reviewNotes: Record<number, string> = {};

  ngOnInit(): void { void this.load(); }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      if (this.auth.account()?.role === 'PATIENT') {
        this.prescriptions.set(await firstValueFrom(this.api.get<PatientPrescription[]>('/patient/medications')));
      } else if (this.auth.account()?.role === 'DOCTOR') {
        this.requests.set(await firstValueFrom(this.api.get<DoctorRefillRequest[]>('/doctor/refill-requests')));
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
}
