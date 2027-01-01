import { Component, inject, OnInit, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { formatLocalSlot } from '../core/appointment-slots';
import { AvailabilitySchedule, AvailabilityWindow, DayOfWeek, DoctorTimeOff, TimeOffBlock, TimeOffConflict } from '../core/models';

@Component({
  imports: [CommonModule, FormsModule],
  template: `
    <div class="page-heading"><div><div class="eyebrow">YOUR SCHEDULE</div><h1>Availability</h1><p>Set recurring hours and date-specific time off in your clinic’s time zone.</p></div></div>
    <div class="notice warning">Each visit is 30 minutes. Changing availability or adding time off does not cancel existing appointments. Changing your time zone reinterprets saved hours and time-off dates; existing appointments stay at their UTC instants.</div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    <section class="card">
      <div class="card-header"><div><div class="eyebrow">RECURRING EVERY WEEK</div><h2>Available hours</h2></div><button class="button secondary" type="button" (click)="add()" [disabled]="!loaded() || loading() || busy() || windows.length >= 336">Add hours</button></div>
      @if (loading()) { <div class="loading">Loading availability…</div> } @else if (!loaded()) {
        <button class="button secondary" type="button" (click)="load()">Retry loading availability</button>
      } @else {
        <label>Clinic time zone<select name="timezone" [(ngModel)]="timezone" [disabled]="busy()">@for (zone of timezones; track zone) { <option [value]="zone">{{ zone }}</option> }</select></label>
        @if (windows.length === 0) { <p class="muted">No available hours. Patients cannot book until you add and save hours.</p> }
        @for (window of windows; track $index; let i = $index) {
          <div class="availability-row">
            <label>Day<select [name]="'day' + i" [(ngModel)]="window.day" [disabled]="busy()">@for (day of days; track day) { <option [ngValue]="day">{{ day }}</option> }</select></label>
            <label>From ({{ timezone }})<select [name]="'start' + i" [(ngModel)]="window.startMinute" [disabled]="busy()">@for (time of starts; track time) { <option [ngValue]="time">{{ displayTime(time) }}</option> }</select></label>
            <label>Until ({{ timezone }})<select [name]="'end' + i" [(ngModel)]="window.endMinute" [disabled]="busy()">@for (time of ends; track time) { <option [ngValue]="time">{{ displayTime(time) }}</option> }</select></label>
            <button type="button" class="button subtle danger-text" (click)="remove(i)" [disabled]="busy()" [attr.aria-label]="'Remove hours ' + (i + 1)">Remove</button>
          </div>
        }
        <button class="button primary" type="button" (click)="save()" [disabled]="busy()">{{ busy() ? 'Saving…' : 'Save availability' }}</button>
      }
    </section>
    <section class="card time-off-card">
      <div class="card-header"><div><div class="eyebrow">DATE-SPECIFIC EXCEPTIONS</div><h2>Time off</h2></div></div>
      <p class="muted">Block a full {{ timezone }} day or a range of hours. During a fall-back transition, the block applies to both occurrences of a repeated local time. Overlapping blocks combine; remove every overlapping block to reopen a slot.</p>
      @if (blockError()) { <div class="notice error" role="alert">{{ blockError() }}</div> }
      @if (blockSuccess()) { <div class="notice success" role="status">{{ blockSuccess() }}</div> }
      @if (blocksLoading()) { <div class="loading">Loading time off…</div> } @else if (!blocksLoaded()) {
        <button class="button secondary" type="button" (click)="loadBlocks()">Retry loading time off</button>
      } @else {
        @if (blocks().length === 0) { <p class="muted">No time off added.</p> }
        @for (block of blocks(); track block.id) {
          <div class="list-row">
            <div class="row-main"><strong>{{ block.date }} · {{ displayTime(block.startMinute) }}–{{ displayTime(block.endMinute) }} {{ timezone }}</strong></div>
            <button type="button" class="button subtle danger-text" (click)="removeBlock(block.id)" [disabled]="blockBusy()" [attr.aria-label]="'Remove time off ' + block.date + ' ' + displayTime(block.startMinute) + ' to ' + displayTime(block.endMinute)">Remove</button>
          </div>
        }
        <form #timeOffForm="ngForm" (ngSubmit)="reviewBlock()" class="form-stack">
          <div class="availability-row">
            <label>Date ({{ timezone }})<input name="blockedDate" type="date" required [(ngModel)]="blockDate" (ngModelChange)="clearPreview()" [disabled]="blockBusy()"></label>
            <label>From ({{ timezone }})<select name="blockedStart" [(ngModel)]="blockStart" (ngModelChange)="clearPreview()" [disabled]="blockBusy()">@for (time of starts; track time) { <option [ngValue]="time">{{ displayTime(time) }}</option> }</select></label>
            <label>Until ({{ timezone }})<select name="blockedEnd" [(ngModel)]="blockEnd" (ngModelChange)="clearPreview()" [disabled]="blockBusy()">@for (time of ends; track time) { <option [ngValue]="time">{{ displayTime(time) }}</option> }</select></label>
          </div>
          <button class="button secondary" type="submit" [disabled]="timeOffForm.invalid || blockBusy()">{{ blockBusy() ? 'Please wait…' : 'Review time off' }}</button>
          @if (preview(); as review) {
            <div class="notice warning" role="status">
              <strong>Review affected appointments</strong>
              @if (review.conflicts.length === 0) { <p>No upcoming scheduled or confirmed appointments are affected.</p> }
              @else {
                <p>These appointments will not be cancelled. Their patients will receive in-app notifications.</p>
                <ul>@for (item of review.conflicts; track item.id) { <li>Appointment #{{ item.id }} · Patient #{{ item.patientId }} · {{ formatSlot(item.startsAt) }} · {{ item.status }}</li> }</ul>
              }
            </div>
            <button class="button primary" type="button" (click)="confirmBlock()" [disabled]="blockBusy()">Confirm time off</button>
          }
        </form>
      }
    </section>
  `,
})
export class AvailabilityPage implements OnInit {
  private readonly api = inject(ApiService);
  protected readonly days: DayOfWeek[] = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];
  protected readonly timezones = ['UTC', ...Intl.supportedValuesOf('timeZone').filter(zone => zone !== 'UTC')].sort();
  protected readonly formatSlot = (slot: string): string => formatLocalSlot(slot, this.timezone);
  protected readonly starts = Array.from({ length: 48 }, (_, index) => index * 30);
  protected readonly ends = this.starts.map(time => time + 30);
  protected readonly loading = signal(true);
  protected readonly loaded = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected readonly blocks = signal<DoctorTimeOff[]>([]);
  protected readonly blocksLoading = signal(true);
  protected readonly blocksLoaded = signal(false);
  protected readonly blockBusy = signal(false);
  protected readonly blockError = signal('');
  protected readonly blockSuccess = signal('');
  protected readonly preview = signal<{ block: TimeOffBlock; conflicts: TimeOffConflict[] } | null>(null);
  protected windows: AvailabilityWindow[] = [];
  protected timezone = 'UTC';
  protected blockDate = '';
  protected blockStart = 0;
  protected blockEnd = 1440;

  ngOnInit(): void { void this.load(); void this.loadBlocks(); }
  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      const schedule = await firstValueFrom(this.api.get<AvailabilitySchedule>('/doctors/me/availability'));
      this.windows = schedule.windows;
      this.timezone = schedule.timezone;
      if (!this.timezones.includes(schedule.timezone)) this.timezones.push(schedule.timezone);
      this.loaded.set(true);
    }
    catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.loading.set(false); }
  }
  protected displayTime(minute: number): string {
    return `${String(Math.floor(minute / 60)).padStart(2, '0')}:${String(minute % 60).padStart(2, '0')}`;
  }
  protected add(): void { this.windows.push({ day: 'MONDAY', startMinute: 540, endMinute: 1020 }); }
  protected remove(index: number): void { this.windows.splice(index, 1); }
  protected async save(): Promise<void> {
    this.error.set('');
    this.success.set('');
    const sorted = [...this.windows].sort((a, b) => this.days.indexOf(a.day) - this.days.indexOf(b.day) || a.startMinute - b.startMinute);
    if (sorted.some((window, index) => window.startMinute >= window.endMinute ||
        (index > 0 && sorted[index - 1].day === window.day && sorted[index - 1].endMinute > window.startMinute))) {
      this.error.set('Each range must end after it starts and must not overlap another range on the same day.');
      return;
    }
    this.busy.set(true);
    try {
      const schedule = await firstValueFrom(this.api.put<AvailabilitySchedule>('/doctors/me/availability', {
        timezone: this.timezone, windows: sorted,
      }));
      this.windows = schedule.windows;
      this.timezone = schedule.timezone;
      this.success.set('Availability saved.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected async loadBlocks(): Promise<void> {
    this.blocksLoading.set(true);
    this.blockError.set('');
    try {
      this.blocks.set(await firstValueFrom(this.api.get<DoctorTimeOff[]>('/doctors/me/time-off')));
      this.blocksLoaded.set(true);
    } catch (error: unknown) { this.blockError.set(errorMessage(error)); }
    finally { this.blocksLoading.set(false); }
  }
  protected clearPreview(): void {
    this.preview.set(null);
    this.blockError.set('');
    this.blockSuccess.set('');
  }
  protected async reviewBlock(): Promise<void> {
    this.blockError.set('');
    this.blockSuccess.set('');
    this.preview.set(null);
    if (!this.blockDate || this.blockStart >= this.blockEnd) {
      this.blockError.set('Choose a date and an end time after the start time.');
      return;
    }
    this.blockBusy.set(true);
    try {
      const block = { date: this.blockDate, startMinute: this.blockStart, endMinute: this.blockEnd };
      const conflicts = await firstValueFrom(this.api.post<TimeOffConflict[]>('/doctors/me/time-off/preview', block));
      this.preview.set({ block, conflicts });
    } catch (error: unknown) { this.blockError.set(errorMessage(error)); }
    finally { this.blockBusy.set(false); }
  }
  protected async confirmBlock(): Promise<void> {
    const review = this.preview();
    if (!review) {
      this.blockError.set('Review the affected appointments before confirming.');
      return;
    }
    this.blockError.set('');
    this.blockBusy.set(true);
    try {
      const block = await firstValueFrom(this.api.post<DoctorTimeOff>('/doctors/me/time-off', {
        block: review.block, acknowledged: review.conflicts.map(({ id, startsAt, status }) => ({ id, startsAt, status })),
      }));
      this.blocks.update(blocks => [...blocks, block].sort((a, b) =>
        a.date.localeCompare(b.date) || a.startMinute - b.startMinute || a.id - b.id));
      this.blockDate = '';
      this.preview.set(null);
      this.blockSuccess.set(`Time off added. ${review.conflicts.length} appointment notification(s) sent. Existing appointments were not cancelled.`);
    } catch (error: unknown) {
      if (error instanceof HttpErrorResponse && error.status === 409) {
        this.preview.set(null);
        this.blockError.set('The affected appointments changed. Review time off again before confirming.');
      } else {
        this.blockError.set(errorMessage(error));
      }
    }
    finally { this.blockBusy.set(false); }
  }
  protected async removeBlock(id: number): Promise<void> {
    this.blockError.set('');
    this.blockSuccess.set('');
    this.blockBusy.set(true);
    try {
      await firstValueFrom(this.api.delete<void>(`/doctors/me/time-off/${id}`));
      this.blocks.update(blocks => blocks.filter(block => block.id !== id));
      this.blockSuccess.set('Time off removed.');
    } catch (error: unknown) { this.blockError.set(errorMessage(error)); }
    finally { this.blockBusy.set(false); }
  }
}
