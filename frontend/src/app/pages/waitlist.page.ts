import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { dateInTimezone, formatLocalSlot, localDate } from '../core/appointment-slots';
import { AppointmentWaitlistEntry, Doctor } from '../core/models';

@Component({
  imports: [CommonModule, FormsModule],
  template: `
    <div class="page-heading"><div><div class="eyebrow">YOUR BACKUP PLAN</div><h1>Appointment waitlist</h1><p>Get notified when a booked slot opens. Joining does not book the appointment.</p></div><button class="button secondary" type="button" (click)="load()" [disabled]="loading()">Refresh</button></div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    <section class="card">
      <div class="card-header"><div><div class="eyebrow">FIND A FULL SLOT</div><h2>Join a waitlist</h2></div></div>
      @if (loading()) { <div class="loading">Loading doctors and waitlists…</div> } @else if (loaded()) {
        <div class="form-stack">
          <label>Doctor<select name="doctor" [(ngModel)]="doctorId" (ngModelChange)="selectDoctor($event)" [disabled]="busy()"><option [ngValue]="null">Select a doctor</option>@for (doctor of doctors(); track doctor.id) { <option [ngValue]="doctor.id">{{ doctor.name }} · {{ doctor.specialization }}</option> }</select></label>
          @if (doctorId) {
            <label>Date in {{ selectedDoctor()?.timezone }}<input name="date" type="date" [(ngModel)]="date" [disabled]="busy()"></label>
            <button type="button" class="button secondary" (click)="loadSlots()" [disabled]="busy() || slotsLoading() || !date">Find booked slots</button>
            @if (slotsLoading()) { <div class="loading">Checking booked slots…</div> }
            @else if (slotsLoaded() && slots().length === 0) { <p class="muted">No future booked slots are available to waitlist for this date.</p> }
            @for (slot of slots(); track slot) {
              <div class="list-row">
                <div class="row-main"><strong>{{ formatSlot(slot) }}</strong><small>Doctor local date: {{ date }}</small></div>
                @if (existingEntry(slot); as entry) {
                  <span class="count-pill">{{ entry.status === 'WAITING' ? 'On waitlist' : entry.status === 'OFFERED' ? 'Offer active' : entry.status }}</span>
                } @else {
                  <button class="button subtle" type="button" (click)="join(slot)" [disabled]="busy()">Join waitlist</button>
                }
              </div>
            }
          }
        </div>
      } @else {
        <button class="button secondary" type="button" (click)="load()">Retry loading waitlists</button>
      }
    </section>
    <section class="card">
      <div class="card-header"><div><div class="eyebrow">YOUR REQUESTS</div><h2>My waitlists</h2></div><span class="count-pill">{{ entries().length }} entries</span></div>
      @if (loaded() && entries().length === 0) { <div class="empty"><strong>No waitlists yet</strong><p>Choose a booked slot above to be notified if it opens.</p></div> }
      @for (entry of entries(); track entry.id) {
        <div class="list-row">
          <div class="row-main">
            <strong>{{ entry.doctorName }} · {{ formatSlot(entry.startsAt) }}</strong>
            <small>{{ entry.status === 'WAITING' ? 'Waiting for an offer' : entry.status === 'OFFERED' ? 'This slot is held for you until ' + formatOfferExpiry(entry.offerExpiresAt) : entry.status === 'BOOKED' ? 'Booked from your waitlist offer' : entry.status === 'EXPIRED' ? 'The offer expired' : entry.status === 'CLOSED' ? 'The slot was booked by another patient' : entry.status === 'NOTIFIED' ? 'A previous waitlist notice was sent' : 'Withdrawn' }}</small>
            @if (entry.status === 'OFFERED') { <button class="button" type="button" (click)="accept(entry)" [disabled]="busy()">Accept offer and book</button> }
          </div>
          @if (entry.status === 'WAITING' || entry.status === 'OFFERED') { <button class="button subtle danger-text" type="button" (click)="withdraw(entry)" [disabled]="busy()" [attr.aria-label]="'Withdraw waitlist for ' + entry.doctorName + ' ' + formatSlot(entry.startsAt)">Withdraw</button> }
        </div>
      }
    </section>
  `,
})
export class WaitlistPage implements OnInit {
  private readonly api = inject(ApiService);
  protected readonly doctors = signal<Doctor[]>([]);
  protected readonly entries = signal<AppointmentWaitlistEntry[]>([]);
  protected readonly slots = signal<string[]>([]);
  protected readonly loading = signal(true);
  protected readonly loaded = signal(false);
  protected readonly slotsLoading = signal(false);
  protected readonly slotsLoaded = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected doctorId: number | null = null;
  protected date = localDate(new Date());
  protected readonly formatSlot = formatLocalSlot;
  protected formatOfferExpiry(value: string | null): string {
    return value ? new Date(value).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' }) : 'soon';
  }

  ngOnInit(): void { void this.load(); }

  protected selectedDoctor(): Doctor | undefined {
    return this.doctors().find(doctor => doctor.id === this.doctorId);
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      const [doctors, entries] = await Promise.all([
        firstValueFrom(this.api.get<Doctor[]>('/doctors')),
        firstValueFrom(this.api.get<AppointmentWaitlistEntry[]>('/waitlist')),
      ]);
      this.doctors.set(doctors);
      this.entries.set(entries);
      this.loaded.set(true);
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.loading.set(false); }
  }

  protected selectDoctor(id: number | null): void {
    this.doctorId = id;
    const doctor = this.selectedDoctor();
    this.date = doctor ? dateInTimezone(new Date(), doctor.timezone) : localDate(new Date());
    this.slots.set([]);
    this.slotsLoaded.set(false);
  }

  protected async loadSlots(): Promise<void> {
    const doctor = this.selectedDoctor();
    if (!doctor || !this.date) return;
    this.slotsLoading.set(true);
    this.slotsLoaded.set(false);
    this.error.set('');
    this.slots.set([]);
    try {
      this.slots.set(await firstValueFrom(this.api.get<string[]>(
        `/doctors/${doctor.id}/waitlist-slots?date=${encodeURIComponent(this.date)}`,
      )));
      this.slotsLoaded.set(true);
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.slotsLoading.set(false); }
  }

  protected existingEntry(slot: string): AppointmentWaitlistEntry | undefined {
    return this.entries().find(entry => entry.doctorId === this.doctorId
      && entry.startsAt === slot && entry.status !== 'WITHDRAWN');
  }

  protected async join(startsAt: string): Promise<void> {
    if (!this.doctorId) return;
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      const entry = await firstValueFrom(this.api.post<AppointmentWaitlistEntry>('/waitlist', {
        doctorId: this.doctorId, startsAt,
      }));
      this.entries.update(entries => [entry, ...entries.filter(item => item.id !== entry.id)]);
      this.success.set('You joined the waitlist. You will be notified if this slot opens; no appointment was booked.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }

  protected async withdraw(entry: AppointmentWaitlistEntry): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      const updated = await firstValueFrom(this.api.delete<AppointmentWaitlistEntry>(`/waitlist/${entry.id}`));
      this.entries.update(entries => entries.map(item => item.id === updated.id ? updated : item));
      this.success.set('Waitlist entry withdrawn.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }

  protected async accept(entry: AppointmentWaitlistEntry): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      const result = await firstValueFrom(this.api.post<{
        appointmentId: number;
        waitlistEntry: AppointmentWaitlistEntry;
      }>(`/waitlist/${entry.id}/accept`, {}));
      this.entries.update(entries => entries.map(item =>
        item.id === result.waitlistEntry.id ? result.waitlistEntry : item));
      await this.load();
      this.success.set('Offer accepted. Your appointment is booked.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
}
