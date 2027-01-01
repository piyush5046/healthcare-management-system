import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { AuditEvent } from '../core/models';

@Component({
  imports: [CommonModule],
  template: `
    <div class="page-heading"><div><div class="eyebrow">ADMINISTRATION</div><h1>Audit events</h1><p>Recent recorded actions in this demo.</p></div><button class="button secondary" type="button" (click)="load()" [disabled]="loading()">Refresh</button></div>
    <div class="notice warning">This is a limited demo audit trail, not a compliance or security monitoring solution.</div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    <section class="card"><div class="card-header"><div><div class="eyebrow">ACTIVITY LOG</div><h2>Recent events</h2></div><span class="count-pill">Latest 100</span></div>
      @if (loading()) { <div class="loading">Loading events…</div> } @else if (events().length === 0) { <div class="empty"><span class="empty-icon">◷</span><strong>No events yet</strong><p>Recorded activity will appear here.</p></div> }
      @for (event of events(); track event.id) { <div class="list-row"><div class="list-avatar">◷</div><div class="row-main"><strong>{{ label(event.action) }}</strong><small>Actor #{{ event.actorId }} · {{ event.resourceType }} #{{ event.resourceId }}</small></div><span class="muted">{{ event.createdAt | date:'short' }}</span></div> }
    </section>
  `,
})
export class AuditPage implements OnInit {
  private readonly api = inject(ApiService);
  protected readonly events = signal<AuditEvent[]>([]);
  protected readonly loading = signal(true);
  protected readonly error = signal('');
  ngOnInit(): void { void this.load(); }
  protected label(value: string): string { return value.toLowerCase().replaceAll('_', ' '); }
  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try { this.events.set(await firstValueFrom(this.api.get<AuditEvent[]>('/audit-events'))); }
    catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.loading.set(false); }
  }
}
