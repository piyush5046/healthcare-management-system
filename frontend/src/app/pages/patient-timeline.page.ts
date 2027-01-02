import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { FhirBundle, PatientTimelineEntry, TimelineCategory } from '../core/models';

type TimelineFilter = 'ALL' | TimelineCategory;

@Component({
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    <div class="page-heading"><div>
      <div class="eyebrow">{{ auth.account()?.role === 'DOCTOR' ? 'PATIENT-CONTROLLED SHARING' : 'YOUR HEALTH RECORD' }}</div>
      <h1>{{ auth.account()?.role === 'DOCTOR' ? 'Shared patient timeline' : 'Health timeline' }}</h1>
      <p>{{ auth.account()?.role === 'DOCTOR'
        ? 'Read-only timeline available only while the patient’s explicit access grant is active.'
        : 'A recent chronological view of visits, results, medication reports, and care updates.' }}</p>
    </div><div class="timeline-toolbar">
      @if (auth.account()?.role === 'PATIENT') {
        <button class="button secondary" type="button" (click)="exportCsv()" [disabled]="loading() || filteredEntries().length === 0 || invalidDateRange()">Download CSV</button>
        <button class="button secondary" type="button" (click)="printSummary()" [disabled]="loading() || filteredEntries().length === 0 || invalidDateRange()">Print / Save PDF</button>
        <button class="button secondary" type="button" (click)="exportFhir()" [disabled]="loading() || entries().length === 0">Download all as FHIR R4</button>
      }
      <button class="button secondary" type="button" (click)="load()" [disabled]="loading()">Refresh</button>
    </div></div>
    <div class="notice warning">Demo only. Up to the latest 100 entries per category are shown. Timeline entries reflect recorded information and are not medical advice.</div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }} <button class="link-button" type="button" (click)="load()">Try again</button></div> }
    <section class="card timeline-card">
      <div class="card-header"><div><div class="eyebrow">RECORDED HISTORY</div><h2>Timeline</h2></div>
        <span class="count-pill">{{ filteredEntries().length }} entries</span></div>
      <div class="admin-date-filters timeline-filters">
        <label>From date<input name="timelineFrom" type="date" [(ngModel)]="fromDate"></label>
        <label>Through date<input name="timelineThrough" type="date" [(ngModel)]="throughDate"></label>
        <label>Category<select name="timelineCategory" [(ngModel)]="category">
          <option value="ALL">All categories</option>
          <option value="APPOINTMENT">Appointments</option>
          <option value="VISIT_SUMMARY">Visit summaries</option>
          <option value="LAB_RESULT">Lab results</option>
          <option value="MEDICATION_RECONCILIATION">Medication reports</option>
          <option value="REFERRAL">Referrals</option>
          <option value="PREVENTIVE_CARE">Preventive care</option>
          <option value="FOLLOW_UP_TASK">Follow-up tasks</option>
        </select></label>
        <button class="button subtle" type="button" (click)="clearFilters()">Clear filters</button>
      </div>
      @if (invalidDateRange()) { <p class="notice error" role="alert">The start date must be on or before the end date.</p> }
      @if (loading()) { <div class="loading">Loading timeline…</div> }
      @else if (filteredEntries().length === 0) {
        <div class="empty"><strong>No timeline entries found</strong><p>Recorded activity that matches these filters will appear here.</p></div>
      }
      @for (entry of filteredEntries(); track entry.id) {
        <article class="detail-item timeline-entry">
          <div class="card-header"><div><span class="badge">{{ categoryLabel(entry.category) }}</span>
            <h3>{{ entry.title }}</h3></div><time>{{ entry.occurredAt | date:'medium':'UTC' }}</time></div>
          @if (entry.detail) { <p class="preserve-lines">{{ entry.detail }}</p> }
          <small>Status: {{ statusLabel(entry.status) }}@if (entry.dueDate) { · Due {{ entry.dueDate | date:'mediumDate':'UTC' }} }</small>
          @if (auth.account()?.role === 'PATIENT') {
            <a class="text-link" [routerLink]="['/appointments']" [queryParams]="{ appointmentId: entry.appointmentId }">
              Open source visit →
            </a>
          } @else { <small>Source visit #{{ entry.appointmentId }}</small> }
        </article>
      }
    </section>
  `,
})
export class PatientTimelinePage implements OnInit {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(ApiService);
  private readonly route = inject(ActivatedRoute);
  protected readonly entries = signal<PatientTimelineEntry[]>([]);
  protected readonly loading = signal(true);
  protected readonly error = signal('');
  protected fromDate = '';
  protected throughDate = '';
  protected category: TimelineFilter = 'ALL';
  private sharedPatientId: number | null = null;

  ngOnInit(): void {
    if (this.auth.account()?.role === 'DOCTOR') {
      const patientId = Number(this.route.snapshot.paramMap.get('patientId'));
      if (!Number.isSafeInteger(patientId) || patientId <= 0) {
        this.error.set('A valid patient ID is required.');
        this.loading.set(false);
        return;
      }
      this.sharedPatientId = patientId;
    }
    void this.load();
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    const path = this.sharedPatientId === null
      ? '/patient/timeline'
      : `/patient/timeline/shared/${this.sharedPatientId}`;
    try {
      this.entries.set(await firstValueFrom(this.api.get<PatientTimelineEntry[]>(path)));
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  protected filteredEntries(): PatientTimelineEntry[] {
    if (this.invalidDateRange()) return [];
    return this.entries().filter(entry => {
      const date = entry.occurredAt.slice(0, 10);
      return (this.category === 'ALL' || entry.category === this.category)
        && (!this.fromDate || date >= this.fromDate)
        && (!this.throughDate || date <= this.throughDate);
    });
  }

  protected invalidDateRange(): boolean {
    return Boolean(this.fromDate && this.throughDate && this.fromDate > this.throughDate);
  }

  protected clearFilters(): void {
    this.fromDate = '';
    this.throughDate = '';
    this.category = 'ALL';
  }

  protected async exportCsv(): Promise<void> {
    let objectUrl: string | null = null;
    this.error.set('');
    try {
      this.entries.set(await firstValueFrom(this.api.post<PatientTimelineEntry[]>(
        '/patient/timeline/export', { format: 'CSV' },
      )));
      const rows: Array<Array<string>> = [
        ['Careline demo', 'Patient health timeline export'],
        ['Exported at (UTC)', new Date().toISOString()],
        ['Category filter', this.category],
        ['From date', this.fromDate || 'All dates'],
        ['Through date', this.throughDate || 'All dates'],
        ['Data window', 'Up to 100 latest entries per category'],
        [],
        ['Recorded at (UTC)', 'Category', 'Title', 'Status', 'Details', 'Due date', 'Appointment ID'],
        ...this.filteredEntries().map(entry => [
          entry.occurredAt, this.categoryLabel(entry.category), entry.title, this.statusLabel(entry.status),
          entry.detail ?? '', entry.dueDate ?? '', String(entry.appointmentId),
        ]),
      ];
      const csv = rows.map(row => row.map(value => this.csvField(value)).join(',')).join('\r\n');
      const blob = new Blob(['\uFEFF', csv], { type: 'text/csv;charset=utf-8' });
      objectUrl = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = objectUrl;
      link.download = `health-timeline-${new Date().toISOString().slice(0, 10)}.csv`;
      document.body.append(link);
      try {
        link.click();
      } finally {
        link.remove();
      }
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      if (objectUrl !== null) URL.revokeObjectURL(objectUrl);
    }
  }

  protected async printSummary(): Promise<void> {
    this.error.set('');
    try {
      this.entries.set(await firstValueFrom(this.api.post<PatientTimelineEntry[]>(
        '/patient/timeline/export', { format: 'PRINT' },
      )));
      document.body.classList.add('printing-health-timeline');
      window.addEventListener('afterprint', () => {
        document.body.classList.remove('printing-health-timeline');
      }, { once: true });
      window.print();
    } catch (error: unknown) {
      document.body.classList.remove('printing-health-timeline');
      this.error.set(errorMessage(error));
    }
  }

  protected async exportFhir(): Promise<void> {
    let objectUrl: string | null = null;
    this.error.set('');
    try {
      const bundle = await firstValueFrom(this.api.post<FhirBundle>('/patient/timeline/export/fhir', {}));
      const blob = new Blob([JSON.stringify(bundle, null, 2)], {
        type: 'application/fhir+json;charset=utf-8',
      });
      objectUrl = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = objectUrl;
      link.download = `health-timeline-fhir-r4-${new Date().toISOString().slice(0, 10)}.json`;
      document.body.append(link);
      try {
        link.click();
      } finally {
        link.remove();
      }
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      if (objectUrl !== null) URL.revokeObjectURL(objectUrl);
    }
  }

  private csvField(value: string): string {
    const safeText = /^[\s\u0000-\u001f]*[=+\-@]/.test(value) ? `'${value}` : value;
    return `"${safeText.replaceAll('"', '""')}"`;
  }

  protected categoryLabel(category: TimelineCategory): string {
    return category === 'APPOINTMENT' ? 'Appointment'
      : category === 'VISIT_SUMMARY' ? 'Visit summary'
        : category === 'LAB_RESULT' ? 'Lab result'
          : category === 'MEDICATION_RECONCILIATION' ? 'Medication report'
            : category === 'REFERRAL' ? 'Referral'
              : category === 'PREVENTIVE_CARE' ? 'Preventive care' : 'Follow-up task';
  }

  protected statusLabel(status: string): string {
    return status.toLowerCase().replaceAll('_', ' ');
  }
}
