import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { PreventiveCareCategory, PreventiveCareItem, PreventiveCareStatus } from '../core/models';

@Component({
  imports: [CommonModule, RouterLink],
  template: `
    <div class="page-heading"><div><div class="eyebrow">PREVENTIVE CARE</div><h1>Screenings and vaccinations</h1><p>Track clinician-entered preventive-care items and their due dates.</p></div><button class="button secondary" type="button" (click)="load()" [disabled]="loading()">Refresh</button></div>
    <div class="notice warning">Demo only. These reminders are entered by your clinician and are not medical advice. Status updates are self-reported and do not book appointments. Confirm care plans with your healthcare professional.</div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    <section class="card"><div class="card-header"><div><div class="eyebrow">YOUR CARE PLAN</div><h2>Preventive-care tracker</h2></div><span class="count-pill">{{ items().length }}</span></div>
      @if (loading()) { <div class="loading">Loading preventive care…</div> }
      @else if (items().length === 0) { <div class="empty"><strong>No preventive-care items yet</strong><p>Items entered by your clinician will appear here with their due dates.</p><a class="text-link" routerLink="/appointments">View appointments →</a></div> }
      @for (item of items(); track item.id) {
        <article class="detail-item">
          <div class="card-header"><div><strong>{{ item.title }}</strong><small>{{ categoryLabel(item.category) }} · Due {{ item.dueDate | date:'longDate':'UTC' }} · Dr. {{ item.doctorName }}</small></div><span class="badge" [class]="item.status.toLowerCase()">{{ statusLabel(item.status) }}</span></div>
          <small>From appointment #{{ item.appointmentId }}</small>
          @if (item.status === 'DUE') {
            <div class="actions">
              <button class="button secondary" type="button" (click)="changeStatus(item, 'SCHEDULED')" [disabled]="busyId() !== null">Mark scheduled</button>
              <button class="button secondary" type="button" (click)="changeStatus(item, 'COMPLETED')" [disabled]="busyId() !== null">Mark completed</button>
              <button class="button subtle" type="button" (click)="changeStatus(item, 'DECLINED')" [disabled]="busyId() !== null">Decline</button>
            </div>
          } @else if (item.status === 'SCHEDULED') {
            <div class="actions">
              <button class="button secondary" type="button" (click)="changeStatus(item, 'COMPLETED')" [disabled]="busyId() !== null">Mark completed</button>
              <button class="button subtle" type="button" (click)="changeStatus(item, 'DECLINED')" [disabled]="busyId() !== null">Decline</button>
            </div>
          }
        </article>
      }
    </section>
  `,
})
export class PreventiveCarePage implements OnInit {
  private readonly api = inject(ApiService);
  protected readonly items = signal<PreventiveCareItem[]>([]);
  protected readonly loading = signal(true);
  protected readonly busyId = signal<number | null>(null);
  protected readonly error = signal('');
  protected readonly success = signal('');

  ngOnInit(): void { void this.load(); }

  protected categoryLabel(category: PreventiveCareCategory): string {
    return category === 'SCREENING' ? 'Screening'
      : category === 'VACCINATION' ? 'Vaccination' : 'Other';
  }

  protected statusLabel(status: PreventiveCareStatus): string {
    return status === 'DUE' ? 'Due'
      : status === 'SCHEDULED' ? 'Scheduled'
        : status === 'COMPLETED' ? 'Completed' : 'Declined';
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      this.items.set(await firstValueFrom(this.api.get<PreventiveCareItem[]>('/patient/preventive-care')));
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.loading.set(false); }
  }

  protected async changeStatus(item: PreventiveCareItem, status: 'SCHEDULED' | 'COMPLETED' | 'DECLINED'): Promise<void> {
    this.busyId.set(item.id);
    this.error.set('');
    this.success.set('');
    try {
      const updated = await firstValueFrom(this.api.patch<PreventiveCareItem>(
        `/patient/preventive-care/${item.id}/status`, { status },
      ));
      this.items.update(items => items.map(current => current.id === updated.id ? updated : current));
      this.success.set(`Preventive-care item marked ${this.statusLabel(status).toLowerCase()}. Your clinician has been notified.`);
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busyId.set(null); }
  }
}
