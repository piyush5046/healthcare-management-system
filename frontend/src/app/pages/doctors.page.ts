import { Component, inject, OnInit, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { formatLocalSlot, localDate, localSlots, localTimeZone } from '../core/appointment-slots';
import { AuthService } from '../core/auth.service';
import { Appointment, Doctor, DoctorInvitation, PublicDoctorReview } from '../core/models';

@Component({
  imports: [CommonModule, FormsModule],
  template: `
    <div class="page-heading"><div><div class="eyebrow">THE CARE TEAM</div><h1>Find a doctor</h1><p>Meet the people available in your demo workspace.</p></div><span class="count-pill">{{ doctors().length }} doctors</span></div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    <div class="two-column"><section class="card"><div class="card-header"><div><div class="eyebrow">DIRECTORY</div><h2>Our doctors</h2></div><button class="button subtle" type="button" (click)="load()" [disabled]="loading()">Refresh</button></div>
      @if (loading()) { <div class="loading">Loading doctors…</div> } @else if (doctors().length === 0) { <div class="empty"><span class="empty-icon">✚</span><strong>No doctors yet</strong><p>An administrator can add a demo doctor.</p></div> }
      @for (doctor of doctors(); track doctor.id) {
        <div class="list-row doctor-row"><div class="list-avatar">{{ doctor.name.charAt(0).toUpperCase() }}</div><div class="row-main"><strong>{{ doctor.name }}</strong><small>{{ doctor.specialization }} · Doctor #{{ doctor.id }}</small>@if ((doctor.reviewCount ?? 0) > 0) { <small class="doctor-rating" aria-label="Average patient rating">★ {{ doctor.averageRating | number:'1.1-1' }} · {{ doctor.reviewCount }} {{ doctor.reviewCount === 1 ? 'review' : 'reviews' }}</small> } @else { <small class="muted">No reviews yet</small> }</div><button class="button subtle" type="button" (click)="toggleReviews(doctor.id)" [attr.aria-expanded]="expandedReviewsDoctorId() === doctor.id" [disabled]="reviewLoadingId() !== null">{{ expandedReviewsDoctorId() === doctor.id ? 'Hide reviews' : 'Read reviews' }}</button>
          @if (auth.account()?.role === 'PATIENT') { <button class="button subtle" type="button" (click)="select(doctor.id)" [disabled]="busy() || referralId !== null">Book</button> }
        </div>
        @if (expandedReviewsDoctorId() === doctor.id) {
          <div class="doctor-reviews">
            @if (reviewLoadingId() === doctor.id) { <div class="loading">Loading reviews…</div> }
            @else if (reviewErrors()[doctor.id]) { <div class="notice error" role="alert">{{ reviewErrors()[doctor.id] }}</div> }
            @else if ((doctorReviews()[doctor.id] ?? []).length === 0) { <p class="muted">No visible reviews yet.</p> }
            @else { @for (review of doctorReviews()[doctor.id]; track review.id) {
              <article class="doctor-review">
                <p class="doctor-review-rating" [attr.aria-label]="review.rating + ' out of 5 stars'">{{ review.rating }} / 5 stars · {{ review.createdAt | date:'mediumDate' }}</p>
                <p class="moderation-comment">{{ review.comment || 'No written comment.' }}</p>
                @if (review.doctorResponse) { <div class="doctor-review-response"><strong>Doctor response</strong><p>{{ review.doctorResponse }}</p></div> }
              </article>
            } }
          </div>
        }
      }
    </section>
    @if (auth.account()?.role === 'PATIENT') {
      <section class="card"><div class="eyebrow">MAKE AN APPOINTMENT</div><h2>Book a visit</h2><p class="muted">Choose a doctor and an available 30-minute slot.</p><form #bookingForm="ngForm" (ngSubmit)="book()" class="form-stack">
        @if (referralId !== null) { <p class="notice">Booking a visit for accepted referral #{{ referralId }}. The referred specialist is selected for you.</p> }
        <label>Doctor<select name="doctor" required [ngModel]="doctorId" (ngModelChange)="select($event)" [disabled]="busy() || referralId !== null"><option [ngValue]="null" disabled>Select a doctor</option>@for (doctor of doctors(); track doctor.id) { <option [ngValue]="doctor.id">{{ doctor.name }} · {{ doctor.specialization }}</option> }</select></label>
        <label>Local date<input name="date" type="date" required [(ngModel)]="date" (ngModelChange)="loadSlots()" [disabled]="busy()"></label>
        @if (slotsLoading()) { <div class="loading">Loading available slots…</div> } @else if (doctorId && date) {
          @if (slotsLoaded() && slots().length === 0) { <p class="muted">No available slots for this date.</p> }
          @if (!slotsLoaded()) { <button class="button secondary" type="button" (click)="loadSlots()">Retry loading slots</button> }
          @if (slots().length) { <label>Available local time<select name="startsAt" required [(ngModel)]="startsAt" [disabled]="busy()"><option value="" disabled>Select a time</option>@for (slot of slots(); track slot) { <option [value]="slot">{{ formatLocalSlot(slot) }}</option> }</select></label> }
        }
        <small class="form-help">Your device time zone: {{ localTimeZone() }}. Each time includes its UTC offset. Availability may change before booking.</small>
        <button class="button primary wide" [disabled]="bookingForm.invalid || !startsAt || slotsLoading() || busy()" type="submit">{{ busy() ? 'Booking…' : 'Book appointment' }} <span>→</span></button>
      </form></section>
    }
    @if (auth.account()?.role === 'ADMIN') {
      <section class="card"><div class="eyebrow">ADMINISTRATION</div><h2>Invite a doctor</h2><p class="muted">The doctor must verify their email and choose a password before activation. Email ownership does not verify licensure.</p><form #doctorForm="ngForm" (ngSubmit)="create()" class="form-stack">
        <label>Full name<input name="name" required maxlength="120" [(ngModel)]="newDoctor.name" placeholder="Demo Doctor"></label>
        <label>Specialization<input name="specialization" required maxlength="120" [(ngModel)]="newDoctor.specialization" placeholder="General care"></label>
        <label>Email address<input name="email" type="email" required email maxlength="254" [(ngModel)]="newDoctor.email" placeholder="doctor@example.com"></label>
        <button class="button primary wide" type="submit" [disabled]="doctorForm.invalid || busy() || invitationBusy() || invitationLoading()">{{ busy() ? 'Inviting…' : 'Send invitation' }} <span>→</span></button>
      </form>
      <h3>Doctor invitations</h3>
      <button class="button subtle" type="button" (click)="loadInvitations()"
        [disabled]="invitationLoading() || invitationBusy() || busy()">Refresh delivery status</button>
      @if (invitationError()) { <p class="notice error" role="alert">{{ invitationError() }}</p> }
      @if (invitationLoading()) { <p>Loading invitations…</p> }
      @else if (invitations().length === 0) { <p class="muted">No pending invitations.</p> }
      @for (invitation of invitations(); track invitation.doctorId) {
        <div class="detail-section">
          <strong>{{ invitation.name }}</strong>
          <small>{{ invitation.email }} · {{ invitation.status.toLowerCase() }} · Expires {{ invitation.expiresAt | date:'medium' }}</small>
          @switch (invitation.deliveryStatus) {
            @case ('QUEUED') {
              <small>Delivery queued. Refresh for an update.
                @if (invitation.deliveryAttempts > 0) {
                  Attempts: {{ invitation.deliveryAttempts }} of 5.
                  @if (invitation.deliveryError === 'SMTP_ERROR' && invitation.nextAttemptAt) {
                    Automatic retry after {{ invitation.nextAttemptAt | date:'medium' }}.
                  }
                }
              </small>
            }
            @case ('SENT') { <small>Accepted by the mail server; inbox delivery is not guaranteed.</small> }
            @case ('FAILED') {
              @if (invitation.deliveryError === 'KEY_ERROR') {
                <small>Delivery failed. Check the outbox encryption key and resend.</small>
              } @else if (invitation.deliveryError === 'EXPIRED') {
                <small>Invitation expired before delivery. Resend to create a new link.</small>
              } @else {
                <small>Delivery failed after {{ invitation.deliveryAttempts }} attempts. Check mail settings and resend.</small>
              }
            }
            @case ('UNKNOWN') { <small>Delivery unknown. If needed, resend; only the newest link works.</small> }
          }
          @if (invitation.lastAttemptAt) { <small>Last delivery attempt: {{ invitation.lastAttemptAt | date:'medium' }}</small> }
          <button class="button subtle" type="button" (click)="resendInvitation(invitation)"
                  [disabled]="invitationBusy() || invitationLoading() || busy()">Resend</button>
          @if (invitation.status !== 'REVOKED') {
            <button class="button subtle" type="button" (click)="revokeInvitation(invitation)"
                    [disabled]="invitationBusy() || invitationLoading() || busy()">Revoke</button>
          }
        </div>
      }
      </section>
    }</div>
  `,
})
export class DoctorsPage implements OnInit {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(ApiService);
  private readonly route = inject(ActivatedRoute);
  protected readonly doctors = signal<Doctor[]>([]);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected readonly invitations = signal<DoctorInvitation[]>([]);
  protected readonly invitationError = signal('');
  protected readonly invitationLoading = signal(false);
  protected readonly invitationBusy = signal(false);
  protected readonly expandedReviewsDoctorId = signal<number | null>(null);
  protected readonly doctorReviews = signal<Record<number, PublicDoctorReview[]>>({});
  protected readonly reviewLoadingId = signal<number | null>(null);
  protected readonly reviewErrors = signal<Record<number, string>>({});
  protected readonly slots = signal<string[]>([]);
  protected readonly slotsLoading = signal(false);
  protected readonly slotsLoaded = signal(false);
  protected readonly localTimeZone = localTimeZone;
  protected readonly formatLocalSlot = formatLocalSlot;
  private slotRequest = 0;
  protected referralId: number | null = null;
  protected doctorId: number | null = null;
  protected date = localDate(new Date());
  protected startsAt = '';
  protected newDoctor = { name: '', specialization: '', email: '' };

  ngOnInit(): void {
    void this.load();
    if (this.auth.account()?.role === 'ADMIN') void this.loadInvitations();
  }
  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      const doctors = await firstValueFrom(this.api.get<Doctor[]>('/doctors'));
      this.doctors.set(doctors);
      const requestedId = this.route.snapshot.queryParamMap.get('doctorId');
      const requestedReferralId = this.route.snapshot.queryParamMap.get('referralId');
      if (this.auth.account()?.role === 'PATIENT' && requestedReferralId !== null) {
        const referralId = Number(requestedReferralId);
        if (!/^[1-9]\d*$/.test(requestedReferralId) || !Number.isSafeInteger(referralId)) {
          this.error.set('This referral booking link is invalid. Open the referral and try again.');
          return;
        }
        this.referralId = referralId;
        if (!requestedId || !/^[1-9]\d*$/.test(requestedId)) {
          this.error.set('The referred specialist is missing from this booking link.');
          return;
        }
      }
      if (this.auth.account()?.role === 'PATIENT' && requestedId && /^[1-9]\d*$/.test(requestedId)) {
        const doctorId = Number(requestedId);
        if (doctors.some(doctor => doctor.id === doctorId)) {
          this.select(doctorId);
        } else if (this.referralId !== null) {
          this.error.set('The referred specialist is unavailable. Refresh the directory and try again.');
        }
      }
    }
    catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.loading.set(false); }
  }
  protected select(id: number | null): void {
    if (this.referralId !== null && this.doctorId !== null && this.doctorId !== id) return;
    this.doctorId = id;
    void this.loadSlots();
  }

  protected async toggleReviews(doctorId: number): Promise<void> {
    if (this.expandedReviewsDoctorId() === doctorId) {
      this.expandedReviewsDoctorId.set(null);
      return;
    }
    this.expandedReviewsDoctorId.set(doctorId);
    if (this.doctorReviews()[doctorId] !== undefined) return;
    this.reviewLoadingId.set(doctorId);
    this.reviewErrors.update(errors => {
      const next = { ...errors };
      delete next[doctorId];
      return next;
    });
    try {
      const reviews = await firstValueFrom(this.api.get<PublicDoctorReview[]>(`/doctors/${doctorId}/reviews`));
      this.doctorReviews.update(items => ({ ...items, [doctorId]: reviews }));
    } catch (error: unknown) {
      this.reviewErrors.update(errors => ({ ...errors, [doctorId]: errorMessage(error) }));
    } finally {
      if (this.reviewLoadingId() === doctorId) this.reviewLoadingId.set(null);
    }
  }

  protected async loadSlots(preserveError = false): Promise<void> {
    const request = ++this.slotRequest;
    const doctorId = this.doctorId;
    const date = this.date;
    this.startsAt = '';
    this.slots.set([]);
    this.slotsLoaded.set(false);
    if (!preserveError) this.error.set('');
    if (!doctorId || !date) { this.slotsLoading.set(false); return; }
    this.slotsLoading.set(true);
    try {
      const doctor = this.doctors().find(item => item.id === doctorId);
      if (!doctor) throw new Error('Doctor details are unavailable. Refresh the directory and try again.');
      const slots = await firstValueFrom(localSlots(this.api, doctorId, date, doctor.timezone));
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

  protected async book(): Promise<void> {
    this.error.set('');
    this.success.set('');
    if (!this.doctorId || !this.slots().includes(this.startsAt) || new Date(this.startsAt).getTime() <= Date.now()) {
      this.error.set('Choose an available future slot.');
      return;
    }
    this.busy.set(true);
    try {
      const request: { doctorId: number; startsAt: string; referralId?: number } = {
        doctorId: this.doctorId,
        startsAt: this.startsAt,
      };
      if (this.referralId !== null) request.referralId = this.referralId;
      await firstValueFrom(this.api.post<Appointment>('/appointments', request));
      this.success.set(this.referralId === null
        ? 'Appointment booked. You can manage it under Appointments.'
        : 'Specialist visit booked and referral scheduled.');
      await this.loadSlots();
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
      await this.loadSlots(true);
    }
    finally { this.busy.set(false); }
  }

  protected async create(): Promise<void> {
    this.error.set('');
    this.success.set('');
    this.busy.set(true);
    try {
      await firstValueFrom(this.api.post<Doctor>('/doctors', this.newDoctor));
      this.newDoctor = { name: '', specialization: '', email: '' };
      await this.loadInvitations();
      this.success.set('Doctor invitation created. The doctor must activate the account before signing in.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }

  protected async loadInvitations(): Promise<void> {
    this.invitationLoading.set(true);
    this.invitationError.set('');
    try {
      this.invitations.set(await firstValueFrom(this.api.get<DoctorInvitation[]>('/doctors/invitations')));
    } catch (error: unknown) {
      this.invitationError.set(errorMessage(error));
    } finally {
      this.invitationLoading.set(false);
    }
  }

  protected async resendInvitation(invitation: DoctorInvitation): Promise<void> {
    this.invitationBusy.set(true);
    this.invitationError.set('');
    this.success.set('');
    try {
      const updated = await firstValueFrom(this.api.post<DoctorInvitation>(
        `/doctors/invitations/${invitation.doctorId}/resend`, {},
      ));
      this.invitations.update(items => items.map(item => item.doctorId === updated.doctorId ? updated : item));
      this.success.set('Invitation resent. Previous links no longer work.');
    } catch (error: unknown) {
      this.invitationError.set(errorMessage(error));
    } finally {
      this.invitationBusy.set(false);
    }
  }

  protected async revokeInvitation(invitation: DoctorInvitation): Promise<void> {
    this.invitationBusy.set(true);
    this.invitationError.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.delete<void>(`/doctors/invitations/${invitation.doctorId}`));
      this.invitations.update(items => items.map(item => item.doctorId === invitation.doctorId
        ? { ...item, status: 'REVOKED', deliveryStatus: item.deliveryStatus === 'QUEUED' ? 'UNKNOWN' : item.deliveryStatus,
          nextAttemptAt: null }
        : item));
      this.success.set('Invitation revoked. The doctor account remains inactive.');
    } catch (error: unknown) {
      this.invitationError.set(errorMessage(error));
    } finally {
      this.invitationBusy.set(false);
    }
  }
}
