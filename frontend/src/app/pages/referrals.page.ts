import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Referral, ReferralStatus } from '../core/models';

@Component({
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    <div class="page-heading"><div><div class="eyebrow">CARE COORDINATION</div><h1>{{ auth.account()?.role === 'DOCTOR' ? 'Referral queue' : 'My referrals' }}</h1><p>{{ auth.account()?.role === 'DOCTOR' ? 'Review referrals assigned to you and update their progress.' : 'Track specialist referrals shared by your doctor.' }}</p></div><button class="button secondary" type="button" (click)="load()" [disabled]="loading()">Refresh</button></div>
    <div class="notice warning">Demo only. Referral reasons and updates must use synthetic information; this workflow does not provide clinical advice.</div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    @if (loading()) { <div class="loading">Loading referrals…</div> }
    @else if (auth.account()?.role === 'PATIENT') {
      <section class="card"><div class="card-header"><div><div class="eyebrow">SPECIALIST CARE</div><h2>Referral history</h2></div><span class="count-pill">{{ referrals().length }}</span></div>
        @if (referrals().length === 0) { <div class="empty"><strong>No referrals yet</strong><p>Referrals shared by your doctor will appear here.</p><a class="text-link" routerLink="/appointments">View appointments →</a></div> }
        @for (referral of referrals(); track referral.id) {
          <article class="detail-item">
            <div class="card-header"><div><strong>{{ referral.receivingDoctorName }}</strong><small>{{ referral.receivingSpecialization }} · Referred by {{ referral.referringDoctorName }}</small></div><span class="badge" [class]="referral.status.toLowerCase()">{{ statusLabel(referral.status) }}</span></div>
            <p class="preserve-lines"><strong>Reason</strong><br>{{ referral.reason }}</p>
            @if (referral.scheduledAt) { <p><strong>Specialist visit scheduled:</strong> {{ referral.scheduledAt | date:'medium' }}</p> }
            @if (referral.outcomeSummary) { <div class="detail-section"><strong>Specialist outcome summary</strong><p class="preserve-lines">{{ referral.outcomeSummary }}</p></div> }
            <small>Updated {{ referral.updatedAt | date:'medium' }}</small>
            <div class="actions">
              <a class="text-link" [routerLink]="['/appointments']" [queryParams]="{ appointmentId: referral.sourceAppointmentId }">View referring visit →</a>
              @if (referral.specialistAppointmentId) {
                <a class="text-link" [routerLink]="['/appointments']" [queryParams]="{ appointmentId: referral.specialistAppointmentId }">View specialist appointment →</a>
              } @else if (referral.status === 'ACCEPTED') {
                <a class="text-link" [routerLink]="['/doctors']" [queryParams]="{ doctorId: referral.receivingDoctorId, referralId: referral.id }">Book specialist visit →</a>
              }
            </div>
          </article>
        }
      </section>
    } @else if (auth.account()?.role === 'DOCTOR') {
      <section class="card"><div class="card-header"><div><div class="eyebrow">REFERRALS I SENT</div><h2>Closed-loop outcomes</h2></div><span class="count-pill">{{ outbox().length }}</span></div>
        @if (outbox().length === 0) { <div class="empty"><strong>No referrals sent</strong><p>Referrals you create will appear here with specialist progress and outcomes.</p></div> }
        @for (referral of outbox(); track referral.id) {
          <article class="detail-item">
            <div class="card-header"><div><strong>Patient #{{ referral.patientId }}</strong><small>{{ referral.receivingDoctorName }} · {{ referral.receivingSpecialization }}</small></div><span class="badge" [class]="referral.status.toLowerCase()">{{ statusLabel(referral.status) }}</span></div>
            <p class="preserve-lines"><strong>Referral reason</strong><br>{{ referral.reason }}</p>
            @if (referral.scheduledAt) { <p><strong>Specialist visit scheduled:</strong> {{ referral.scheduledAt | date:'medium' }}</p> }
            @if (referral.outcomeSummary) { <div class="detail-section"><strong>Outcome summary</strong><p class="preserve-lines">{{ referral.outcomeSummary }}</p><small>Completed {{ referral.completedAt | date:'medium' }}</small></div> }
            <a class="text-link" [routerLink]="['/appointments']" [queryParams]="{ appointmentId: referral.sourceAppointmentId }">View referring visit →</a>
          </article>
        }
      </section>
      <section class="card"><div class="card-header"><div><div class="eyebrow">ACTIVE REFERRALS</div><h2>Assigned referrals</h2></div><span class="count-pill">{{ referrals().length }}</span></div>
        @if (referrals().length === 0) { <div class="empty"><strong>No active referrals</strong><p>New referrals from other clinicians will appear here.</p></div> }
        @for (referral of referrals(); track referral.id) {
          <article class="detail-item">
            <div class="card-header"><div><strong>Patient #{{ referral.patientId }}</strong><small>{{ referral.receivingSpecialization }} · Referred by {{ referral.referringDoctorName }} · Appointment #{{ referral.sourceAppointmentId }}</small></div><span class="badge" [class]="referral.status.toLowerCase()">{{ statusLabel(referral.status) }}</span></div>
            <p class="preserve-lines"><strong>Referral reason</strong><br>{{ referral.reason }}</p>
            <small>Received {{ referral.createdAt | date:'medium' }}</small>
            @if (referral.scheduledAt) { <p><strong>Specialist visit scheduled:</strong> {{ referral.scheduledAt | date:'medium' }}</p> }
            <div class="actions">
              @if (referral.status === 'REQUESTED') {
                <button class="button secondary" type="button" (click)="transition(referral, 'ACCEPTED')" [disabled]="busyId() !== null">Accept</button>
                <button class="button subtle" type="button" (click)="transition(referral, 'DECLINED')" [disabled]="busyId() !== null">Decline</button>
              } @else if (referral.status === 'ACCEPTED') {
                <label>Specialist appointment date and time
                  <input type="datetime-local" [name]="'scheduledAt' + referral.id"
                         [(ngModel)]="scheduledAtDraft[referral.id]">
                </label>
                <button class="button secondary" type="button" (click)="transition(referral, 'SCHEDULED')"
                        [disabled]="busyId() !== null || !scheduledAtDraft[referral.id]">Mark scheduled</button>
              } @else if (referral.status === 'SCHEDULED') {
                <label>Outcome summary
                  <textarea [name]="'outcomeSummary' + referral.id" rows="3" maxlength="2000"
                            [(ngModel)]="outcomeDraft[referral.id]"
                            placeholder="Synthetic summary for the referring clinician and patient"></textarea>
                </label>
                <button class="button secondary" type="button" (click)="transition(referral, 'COMPLETED')"
                        [disabled]="busyId() !== null || !outcomeDraft[referral.id]?.trim()">Complete and send outcome</button>
              }
            </div>
          </article>
        }
      </section>
    }
  `,
})
export class ReferralsPage implements OnInit {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(ApiService);
  protected readonly referrals = signal<Referral[]>([]);
  protected readonly outbox = signal<Referral[]>([]);
  protected readonly loading = signal(true);
  protected readonly busyId = signal<number | null>(null);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected scheduledAtDraft: Record<number, string> = {};
  protected outcomeDraft: Record<number, string> = {};

  ngOnInit(): void { void this.load(); }

  protected statusLabel(status: ReferralStatus): string {
    return status === 'REQUESTED' ? 'Requested'
      : status === 'ACCEPTED' ? 'Accepted'
        : status === 'DECLINED' ? 'Declined'
          : status === 'SCHEDULED' ? 'Scheduled' : 'Completed';
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      const path = this.auth.account()?.role === 'PATIENT' ? '/patient/referrals' : '/doctor/referral-queue';
      if (this.auth.account()?.role === 'PATIENT') {
        this.referrals.set(await firstValueFrom(this.api.get<Referral[]>(path)));
        this.outbox.set([]);
      } else {
        const [incoming, outgoing] = await Promise.all([
          firstValueFrom(this.api.get<Referral[]>(path)),
          firstValueFrom(this.api.get<Referral[]>('/doctor/referral-outbox')),
        ]);
        this.referrals.set(incoming);
        this.outbox.set(outgoing);
      }
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.loading.set(false); }
  }

  protected async transition(referral: Referral, status: 'ACCEPTED' | 'DECLINED' | 'SCHEDULED' | 'COMPLETED'): Promise<void> {
    const request: { status: typeof status; scheduledAt?: string; outcomeSummary?: string } = { status };
    if (status === 'SCHEDULED') {
      const localDate = this.scheduledAtDraft[referral.id];
      const parsedDate = localDate ? new Date(localDate) : null;
      if (parsedDate === null || Number.isNaN(parsedDate.getTime()) || parsedDate <= new Date()) {
        this.error.set('Enter a future specialist appointment date and time.');
        return;
      }
      request.scheduledAt = parsedDate.toISOString();
    }
    if (status === 'COMPLETED') {
      const summary = (this.outcomeDraft[referral.id] ?? '').trim();
      if (!summary) {
        this.error.set('Enter an outcome summary before completing this referral.');
        return;
      }
      request.outcomeSummary = summary;
    }
    this.busyId.set(referral.id);
    this.error.set('');
    this.success.set('');
    try {
      const updated = await firstValueFrom(this.api.patch<Referral>(
        `/doctor/referrals/${referral.id}/status`, request,
      ));
      if (status === 'DECLINED' || status === 'COMPLETED') {
        this.referrals.update(items => items.filter(item => item.id !== referral.id));
      } else {
        this.referrals.update(items => items.map(item => item.id === referral.id ? updated : item));
      }
      this.success.set(status === 'COMPLETED'
        ? 'Referral completed and outcome shared with the patient and referring doctor.'
        : `Referral marked ${this.statusLabel(status).toLowerCase()}.`);
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busyId.set(null); }
  }
}
