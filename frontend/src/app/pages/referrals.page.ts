import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Referral, ReferralStatus } from '../core/models';

@Component({
  imports: [CommonModule, RouterLink],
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
            <small>Updated {{ referral.updatedAt | date:'medium' }}</small>
            <div class="actions"><a class="text-link" [routerLink]="['/appointments']" [queryParams]="{ appointmentId: referral.sourceAppointmentId }">View referring visit →</a>@if (referral.status !== 'DECLINED' && referral.status !== 'COMPLETED') { <a class="text-link" [routerLink]="['/doctors']" [queryParams]="{ doctorId: referral.receivingDoctorId }">Book with specialist →</a> }</div>
          </article>
        }
      </section>
    } @else if (auth.account()?.role === 'DOCTOR') {
      <section class="card"><div class="card-header"><div><div class="eyebrow">ACTIVE REFERRALS</div><h2>Assigned referrals</h2></div><span class="count-pill">{{ referrals().length }}</span></div>
        @if (referrals().length === 0) { <div class="empty"><strong>No active referrals</strong><p>New referrals from other clinicians will appear here.</p></div> }
        @for (referral of referrals(); track referral.id) {
          <article class="detail-item">
            <div class="card-header"><div><strong>Patient #{{ referral.patientId }}</strong><small>{{ referral.receivingSpecialization }} · Referred by {{ referral.referringDoctorName }} · Appointment #{{ referral.sourceAppointmentId }}</small></div><span class="badge" [class]="referral.status.toLowerCase()">{{ statusLabel(referral.status) }}</span></div>
            <p class="preserve-lines"><strong>Referral reason</strong><br>{{ referral.reason }}</p>
            <small>Received {{ referral.createdAt | date:'medium' }}</small>
            <div class="actions">
              @if (referral.status === 'REQUESTED') {
                <button class="button secondary" type="button" (click)="transition(referral, 'ACCEPTED')" [disabled]="busyId() !== null">Accept</button>
                <button class="button subtle" type="button" (click)="transition(referral, 'DECLINED')" [disabled]="busyId() !== null">Decline</button>
              } @else if (referral.status === 'ACCEPTED') {
                <button class="button secondary" type="button" (click)="transition(referral, 'SCHEDULED')" [disabled]="busyId() !== null">Mark scheduled</button>
              } @else if (referral.status === 'SCHEDULED') {
                <button class="button secondary" type="button" (click)="transition(referral, 'COMPLETED')" [disabled]="busyId() !== null">Mark completed</button>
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
  protected readonly loading = signal(true);
  protected readonly busyId = signal<number | null>(null);
  protected readonly error = signal('');
  protected readonly success = signal('');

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
      this.referrals.set(await firstValueFrom(this.api.get<Referral[]>(path)));
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.loading.set(false); }
  }

  protected async transition(referral: Referral, status: 'ACCEPTED' | 'DECLINED' | 'SCHEDULED' | 'COMPLETED'): Promise<void> {
    this.busyId.set(referral.id);
    this.error.set('');
    this.success.set('');
    try {
      const updated = await firstValueFrom(this.api.patch<Referral>(
        `/doctor/referrals/${referral.id}/status`, { status },
      ));
      if (status === 'DECLINED' || status === 'COMPLETED') {
        this.referrals.update(items => items.filter(item => item.id !== referral.id));
      } else {
        this.referrals.update(items => items.map(item => item.id === referral.id ? updated : item));
      }
      this.success.set(`Referral marked ${this.statusLabel(status).toLowerCase()}.`);
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busyId.set(null); }
  }
}
