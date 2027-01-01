import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { firstValueFrom, forkJoin, of } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Appointment, Invoice } from '../core/models';

@Component({
  imports: [CommonModule, FormsModule],
  template: `
    <div class="page-heading"><div><div class="eyebrow">PAYMENTS & RECORDS</div><h1>Billing</h1><p>Review and manage demo invoices.</p></div><span class="count-pill">{{ invoices().length }} invoices</span></div>
    <div class="notice warning">Demo invoices only. Marking an invoice paid does not process or verify a payment.</div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    <div class="two-column"><section class="card"><div class="card-header"><div><div class="eyebrow">BILLING HISTORY</div><h2>Invoices</h2></div><button class="button subtle" type="button" (click)="load()" [disabled]="loading()">Refresh</button></div>
      @if (loading()) { <div class="loading">Loading invoices…</div> } @else if (invoices().length === 0) { <div class="empty"><span class="empty-icon">▤</span><strong>No invoices yet</strong><p>Invoices for completed appointments will appear here.</p></div> }
      @for (invoice of invoices(); track invoice.id) { <div class="list-row"><div class="list-avatar">▤</div><div class="row-main"><strong>{{ invoice.amount | number:'1.2-2' }} {{ invoice.currency }}</strong><small>Invoice #{{ invoice.id }} · Appointment #{{ invoice.appointmentId }} · {{ invoice.createdAt | date:'mediumDate' }}</small></div><span class="badge" [class]="invoice.status.toLowerCase()">{{ invoice.status }}</span>@if (auth.account()?.role === 'ADMIN' && invoice.status === 'OPEN') { <button class="button subtle" type="button" (click)="markPaid(invoice)" [disabled]="busy()">Mark paid</button> }</div> }
    </section>
    @if (auth.account()?.role === 'ADMIN') { <section class="card"><div class="eyebrow">ADMINISTRATION</div><h2>Create an invoice</h2><p class="muted">Issue one demo invoice for a completed appointment.</p><form #invoiceForm="ngForm" (ngSubmit)="create()" class="form-stack">
      <label>Completed appointment<select name="appointment" required [(ngModel)]="appointmentId"><option [ngValue]="null" disabled>Select an appointment</option>@for (appointment of completedAppointments(); track appointment.id) { <option [ngValue]="appointment.id">#{{ appointment.id }} · Patient #{{ appointment.patientId }}</option> }</select></label>
      <label>Amount<input name="amount" type="number" min="0.01" max="99999999.99" step="0.01" required [(ngModel)]="amount" placeholder="0.00"></label>
      <label>Currency<input name="currency" required pattern="[A-Z]{3}" maxlength="3" [(ngModel)]="currency" placeholder="USD"><small class="form-help">Three uppercase currency letters, e.g. USD or INR.</small></label>
      <button class="button primary wide" type="submit" [disabled]="invoiceForm.invalid || busy()">{{ busy() ? 'Creating…' : 'Create demo invoice' }} <span>→</span></button>
    </form></section> }</div>
  `,
})
export class InvoicesPage implements OnInit {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(ApiService);
  protected readonly invoices = signal<Invoice[]>([]);
  protected readonly completedAppointments = signal<Appointment[]>([]);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected appointmentId: number | null = null;
  protected amount: number | null = null;
  protected currency = 'USD';

  ngOnInit(): void { void this.load(); }
  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      const data = await firstValueFrom(forkJoin({
        invoices: this.api.get<Invoice[]>('/invoices'),
        appointments: this.auth.account()?.role === 'ADMIN' ? this.api.get<Appointment[]>('/appointments') : of([] as Appointment[]),
      }));
      this.invoices.set(data.invoices.sort((a, b) => b.id - a.id));
      const billed = new Set(data.invoices.map(invoice => invoice.appointmentId));
      this.completedAppointments.set(data.appointments.filter(a => a.status === 'COMPLETED' && !billed.has(a.id)));
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.loading.set(false); }
  }
  protected async create(): Promise<void> {
    if (this.appointmentId === null || this.amount === null) {
      this.error.set('Select an appointment and enter an amount.');
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.post<Invoice>('/invoices', {
        appointmentId: this.appointmentId, amount: this.amount, currency: this.currency,
      }));
      this.appointmentId = null;
      this.amount = null;
      await this.load();
      this.success.set('Demo invoice created.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
  protected async markPaid(invoice: Invoice): Promise<void> {
    if (!window.confirm('Mark this demo invoice paid? No payment will be processed.')) return;
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.patch<Invoice>(`/invoices/${invoice.id}/mark-paid`));
      await this.load();
      this.success.set('Demo invoice marked paid.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
}
