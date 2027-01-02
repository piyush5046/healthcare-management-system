import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { firstValueFrom, forkJoin, of } from 'rxjs';
import { localDate } from '../core/appointment-slots';
import { ApiService, errorMessage } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Appointment, CareAction, Doctor, Notification, PatientCareOverview } from '../core/models';

@Component({
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    <div class="page-heading"><div><div class="eyebrow">{{ auth.account()?.role === 'ADMIN' ? 'ADMINISTRATION' : 'YOUR WORKSPACE' }}</div><h1>{{ auth.account()?.role === 'ADMIN' ? 'Operations overview' : auth.account()?.role === 'PATIENT' ? 'Your care overview' : 'Doctor workspace' }}</h1><p>{{ auth.account()?.role === 'ADMIN' ? 'Appointment outcomes and doctor workload across your care workspace.' : auth.account()?.role === 'PATIENT' ? 'Appointments, results, and follow-up actions in one place.' : 'Your schedule and patient follow-up tasks that need attention.' }}</p></div><a class="button secondary" routerLink="/appointments">{{ auth.account()?.role === 'ADMIN' ? 'Manage appointments' : 'View appointments' }} <span>→</span></a></div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }} <button class="link-button" (click)="load()">Try again</button></div> }
    @if (loading()) { <div class="loading">Loading your overview…</div> } @else {
      @if (auth.account()?.role === 'ADMIN') {
        <section class="card admin-report">
          <div class="admin-report-heading"><div><div class="eyebrow">REPORTING PERIOD</div><h2>Appointment outcomes</h2></div><div class="actions"><button class="button secondary" type="button" (click)="exportReport()" [disabled]="invalidDateRange()">Export CSV</button><button class="button subtle" type="button" (click)="clearDateRange()" [disabled]="!fromDate && !throughDate">Clear dates</button></div></div>
          <div class="admin-date-filters">
            <label>From date<input name="adminFromDate" type="date" [(ngModel)]="fromDate"></label>
            <label>Through date<input name="adminThroughDate" type="date" [(ngModel)]="throughDate"></label>
            <span class="muted">{{ fromDate || throughDate ? 'Metrics reflect the selected dates.' : 'Metrics include all appointment dates.' }}</span>
          </div>
          @if (invalidDateRange()) { <p class="notice error" role="alert">The start date must be on or before the end date.</p> }
        </section>
        <div class="stat-grid admin-stat-grid">
          <article class="stat-card"><div class="stat-top"><span>APPOINTMENTS</span><span class="stat-icon mint">▦</span></div><strong>{{ metrics().total }}</strong><small>In the selected period</small></article>
          <article class="stat-card"><div class="stat-top"><span>COMPLETED</span><span class="stat-icon mint">✓</span></div><strong>{{ metrics().completed }}</strong><small>Visits completed</small></article>
          <article class="stat-card"><div class="stat-top"><span>CANCELLED</span><span class="stat-icon peach">×</span></div><strong>{{ metrics().cancelled }}</strong><small>Visits cancelled</small></article>
          <article class="stat-card"><div class="stat-top"><span>NO-SHOWS</span><span class="stat-icon blue">!</span></div><strong>{{ metrics().noShows }}</strong><small>Missed appointments</small></article>
        </div>
        <div class="two-column admin-dashboard-grid">
          <section class="card"><div class="card-header"><div><div class="eyebrow">BY DOCTOR</div><h2>Appointment workload</h2></div><span class="count-pill">{{ workload().length }} doctors</span></div>
            @if (workload().length === 0) { <div class="empty"><strong>No doctors found</strong><p>Add a doctor to see workload here.</p><a class="text-link" routerLink="/doctors">Manage doctors →</a></div> }
            @else if (metrics().total === 0) { <div class="empty"><strong>No appointments in this period</strong><p>Choose a wider date range to see doctor workload.</p></div> }
            @else { @for (item of workload(); track item.id) { <div class="workload-row"><div class="workload-label"><strong>{{ item.name }}</strong><span>{{ item.count }} {{ item.count === 1 ? 'appointment' : 'appointments' }}</span></div><div class="workload-track" role="meter" [attr.aria-label]="item.name + ' appointment workload'" [attr.aria-valuenow]="item.count" [attr.aria-valuemin]="0" [attr.aria-valuemax]="maxWorkload()"><span [style.width.%]="workloadBarWidth(item.count)"></span></div></div> } }
          </section>
          <section class="card guide-card"><div class="eyebrow">ADMIN TOOLS</div><h2>Workspace management</h2><p>Open an area to manage the service or review recorded activity.</p><div class="guide-links"><a routerLink="/appointments"><span>01</span><div><strong>Appointments</strong><small>Review the full schedule</small></div><b>→</b></a><a routerLink="/doctors"><span>02</span><div><strong>Doctors</strong><small>Manage the directory</small></div><b>→</b></a><a routerLink="/admin/reviews"><span>03</span><div><strong>Review moderation</strong><small>Hide sensitive feedback</small></div><b>→</b></a><a routerLink="/audit"><span>04</span><div><strong>Audit events</strong><small>Review recorded actions</small></div><b>→</b></a></div></section>
        </div>
      } @else {
        <div class="stat-grid">
          <article class="stat-card"><div class="stat-top"><span>APPOINTMENTS</span><span class="stat-icon mint">▦</span></div><strong>{{ appointments().length }}</strong><small>In your workspace</small></article>
          <article class="stat-card"><div class="stat-top"><span>DOCTORS</span><span class="stat-icon blue">✚</span></div><strong>{{ doctors().length }}</strong><small>Available in the directory</small></article>
          <article class="stat-card"><div class="stat-top"><span>NOTIFICATIONS</span><span class="stat-icon peach">◇</span></div><strong>{{ unread() }}</strong><small>Unread updates</small></article>
        </div>
        @if (auth.account()?.role === 'PATIENT' && patientCare(); as care) {
          <div class="overview-grid care-overview-grid">
            <section class="card"><div class="card-header"><div><div class="eyebrow">COMING UP</div><h2>Upcoming appointments</h2></div><span class="count-pill">{{ care.upcomingAppointments.length }}</span></div>
              @if (care.upcomingAppointments.length === 0) { <div class="empty"><strong>No upcoming appointments</strong><p>New visits will appear here once scheduled.</p><a class="text-link" routerLink="/doctors">Explore doctors →</a></div> }
              @for (appointment of care.upcomingAppointments; track appointment.id) {
                <div class="list-row"><div class="list-avatar">✚</div><div class="row-main"><strong>{{ appointment.doctorName }}</strong><small>{{ appointment.startsAt | date:'medium' }} · {{ appointment.status }}</small></div><a class="text-link" [routerLink]="['/appointments']" [queryParams]="{ appointmentId: appointment.id }">Visit →</a></div>
              }
            </section>
            <section class="card"><div class="card-header"><div><div class="eyebrow">YOUR NEXT STEPS</div><h2>Care action plan</h2></div><span class="count-pill">{{ care.actionItems.length }}</span></div>
              @if (care.actionItems.length === 0) { <div class="empty"><strong>No open care-plan items</strong><p>New clinician-shared tasks and care updates will appear here.</p></div> }
              @for (item of care.actionItems; track item.id) {
                <div class="list-row">
                  <div class="list-avatar">{{ item.state === 'ACTION_REQUIRED' ? '!' : item.state === 'SCHEDULED' ? '▦' : '…' }}</div>
                  <div class="row-main"><strong>{{ item.title }}</strong>
                    <small>{{ actionCategoryLabel(item.category) }} · {{ item.overdue ? 'Overdue' : item.dueDate ? 'Due ' + (item.dueDate | date:'mediumDate':'UTC') : 'No due date' }} · Owner: {{ item.ownerName }}</small>
                    @if (item.detail) { <small>{{ item.detail }}</small> }
                  </div>
                  <span class="badge" [class]="item.state.toLowerCase()">{{ actionStateLabel(item.state) }}</span>
                  <a class="text-link" [routerLink]="actionRoute(item)" [queryParams]="actionQuery(item)">{{ actionLinkLabel(item) }} →</a>
                </div>
              }
            </section>
            <section class="card"><div class="card-header"><div><div class="eyebrow">RECENT RESULTS</div><h2>Lab results</h2></div><span class="count-pill">{{ care.recentResults.length }}</span></div>
              @if (care.recentResults.length === 0) { <div class="empty"><strong>No results shared yet</strong><p>Published results will appear here.</p></div> }
              @for (result of care.recentResults; track result.id) {
                <div class="detail-item"><strong>{{ result.testName }}</strong><small>{{ result.resultedAt | date:'medium' }}</small><p class="preserve-lines">{{ result.result }}</p><a class="text-link" [routerLink]="['/appointments']" [queryParams]="{ appointmentId: result.appointmentId }">View visit →</a></div>
              }
            </section>
            <section class="card"><div class="card-header"><div><div class="eyebrow">VISIT NOTES</div><h2>Recent summaries</h2></div><span class="count-pill">{{ care.recentSummaries.length }}</span></div>
              @if (care.recentSummaries.length === 0) { <div class="empty"><strong>No summaries shared yet</strong><p>Visit summaries will appear here after your doctor shares them.</p></div> }
              @for (summary of care.recentSummaries; track summary.appointmentId) {
                <div class="detail-item"><strong>{{ summary.updatedAt | date:'mediumDate' }}</strong><p class="preserve-lines">{{ summary.summary }}</p><a class="text-link" [routerLink]="['/appointments']" [queryParams]="{ appointmentId: summary.appointmentId }">View visit →</a></div>
              }
            </section>
          </div>
        }
        @if (auth.account()?.role === 'DOCTOR') {
          <section class="card doctor-task-queue"><div class="card-header"><div><div class="eyebrow">CARE ACTION QUEUE</div><h2>Needs attention</h2></div><span class="count-pill">{{ doctorActionItems().length }}</span></div>
            @if (doctorActionItems().length === 0) { <div class="empty"><strong>No care actions need attention</strong><p>Overdue tasks, patient questions, and reviews will appear here.</p></div> }
            @for (item of doctorActionItems(); track item.id) {
              <div class="list-row">
                <div class="list-avatar">!</div>
                <div class="row-main"><strong>{{ item.title }}</strong><small>Patient #{{ item.patientId }} · {{ actionCategoryLabel(item.category) }}@if (item.dueDate) { · Due {{ item.dueDate | date:'mediumDate':'UTC' }} }</small>@if (item.detail) { <small>{{ item.detail }}</small> }</div>
                <span class="badge" [class]="item.overdue ? 'overdue' : 'open'">{{ item.overdue ? 'Overdue' : 'Needs review' }}</span>
                <a class="text-link" [routerLink]="actionRoute(item)" [queryParams]="actionQuery(item)">{{ item.category === 'LAB_RESULT_QUESTION' ? actionLinkLabel(item) : 'Review' }} →</a>
              </div>
            }
          </section>
        }
        <div class="overview-grid"><section class="card"><div class="card-header"><div><div class="eyebrow">AT A GLANCE</div><h2>Recent appointments</h2></div><a class="text-link" routerLink="/appointments">View all →</a></div>
          @if (appointments().length === 0) { <div class="empty"><span class="empty-icon">▦</span><strong>No appointments yet</strong><p>Your appointments will appear here once they’re scheduled.</p>@if (auth.account()?.role === 'PATIENT') { <a class="text-link" routerLink="/doctors">Explore doctors →</a> }</div> }
          @for (appointment of appointments().slice(0, 5); track appointment.id) { <div class="list-row"><div class="list-avatar">✚</div><div class="row-main"><strong>Appointment #{{ appointment.id }}</strong><small>Doctor #{{ appointment.doctorId }} · {{ appointment.startsAt | date:'medium' }}</small></div><span class="badge" [class]="appointment.status.toLowerCase()">{{ appointment.status }}</span></div> }
        </section>
        <section class="card guide-card"><div class="eyebrow">GETTING STARTED</div><h2>Everything in one place.</h2><p>Choose an area to explore the demo and see how your workspace comes together.</p><div class="guide-links"><a routerLink="/doctors"><span>01</span><div><strong>Meet the doctors</strong><small>Browse the directory</small></div><b>→</b></a><a routerLink="/appointments"><span>02</span><div><strong>Manage appointments</strong><small>Keep track of your visits</small></div><b>→</b></a><a routerLink="/notifications"><span>03</span><div><strong>Stay up to date</strong><small>Check your notifications</small></div><b>→</b></a></div></section></div>
      }
    }
  `,
})
export class OverviewPage implements OnInit {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(ApiService);
  protected readonly appointments = signal<Appointment[]>([]);
  protected readonly doctors = signal<Doctor[]>([]);
  protected readonly unread = signal(0);
  protected readonly patientCare = signal<PatientCareOverview | null>(null);
  protected readonly doctorActionItems = signal<CareAction[]>([]);
  protected readonly loading = signal(true);
  protected readonly error = signal('');
  protected fromDate = '';
  protected throughDate = '';

  ngOnInit(): void { void this.load(); }
  protected filteredAppointments(): Appointment[] {
    if (this.invalidDateRange()) return [];
    return this.appointments().filter(appointment => {
      const date = localDate(new Date(appointment.startsAt));
      return (!this.fromDate || date >= this.fromDate) && (!this.throughDate || date <= this.throughDate);
    });
  }
  protected metrics(): { total: number; completed: number; cancelled: number; noShows: number } {
    const appointments = this.filteredAppointments();
    return {
      total: appointments.length,
      completed: appointments.filter(appointment => appointment.status === 'COMPLETED').length,
      cancelled: appointments.filter(appointment => appointment.status === 'CANCELLED').length,
      noShows: appointments.filter(appointment => appointment.status === 'NO_SHOW').length,
    };
  }
  protected workload(): Array<{ id: number; name: string; count: number }> {
    const counts = new Map<number, number>();
    for (const appointment of this.filteredAppointments()) {
      counts.set(appointment.doctorId, (counts.get(appointment.doctorId) ?? 0) + 1);
    }
    return this.doctors().map(doctor => ({
      id: doctor.id,
      name: doctor.name,
      count: counts.get(doctor.id) ?? 0,
    })).sort((a, b) => b.count - a.count || a.name.localeCompare(b.name));
  }
  protected maxWorkload(): number { return Math.max(...this.workload().map(item => item.count), 1); }
  protected workloadBarWidth(count: number): number { return count === 0 ? 0 : Math.round(count / this.maxWorkload() * 100); }
  protected invalidDateRange(): boolean { return Boolean(this.fromDate && this.throughDate && this.fromDate > this.throughDate); }
  protected clearDateRange(): void {
    this.fromDate = '';
    this.throughDate = '';
  }
  protected reportCsv(): string {
    const metrics = this.metrics();
    const rows: Array<Array<string | number>> = [
      ['Report', 'Appointment operations'],
      ['From date', this.fromDate || 'All dates'],
      ['Through date', this.throughDate || 'All dates'],
      [],
      ['Metric', 'Appointments'],
      ['Total appointments', metrics.total],
      ['Completed', metrics.completed],
      ['Cancelled', metrics.cancelled],
      ['No-shows', metrics.noShows],
      [],
      ['Doctor', 'Appointments'],
      ...this.workload().map(doctor => [doctor.name, doctor.count]),
    ];
    return rows.map(row => row.map(value => this.csvField(value)).join(',')).join('\r\n');
  }
  protected exportReport(): void {
    const blob = new Blob(['\uFEFF', this.reportCsv()], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `appointment-report-${this.fromDate || 'all'}-${this.throughDate || 'all'}.csv`;
    document.body.append(link);
    try {
      link.click();
    } finally {
      link.remove();
      URL.revokeObjectURL(url);
    }
  }
  private csvField(value: string | number): string {
    const text = String(value);
    const safeText = /^[\s\u0000-\u001f]*[=+\-@]/.test(text) ? `'${text}` : text;
    return `"${safeText.replaceAll('"', '""')}"`;
  }
  protected actionCategoryLabel(category: CareAction['category']): string {
    return category === 'FOLLOW_UP_TASK' ? 'Follow-up task'
      : category === 'LAB_RESULT_QUESTION' ? 'Lab result question'
        : category === 'MEDICATION_RECONCILIATION' ? 'Medication reconciliation'
          : category === 'PREVENTIVE_CARE' ? 'Preventive care' : 'Specialist referral';
  }
  protected actionStateLabel(state: CareAction['state']): string {
    return state === 'ACTION_REQUIRED' ? 'Action required'
      : state === 'WAITING_FOR_CLINICIAN' ? 'Waiting for clinician' : 'Scheduled';
  }
  protected actionRoute(item: CareAction): string {
    if (item.category === 'FOLLOW_UP_TASK') return '/appointments';
    if (item.category === 'LAB_RESULT_QUESTION') {
      return this.auth.account()?.role === 'DOCTOR' ? '/doctor/lab-result-follow-ups' : '/appointments';
    }
    return item.category === 'MEDICATION_RECONCILIATION' ? '/medications'
      : item.category === 'PREVENTIVE_CARE' ? '/preventive-care' : '/referrals';
  }
  protected actionQuery(item: CareAction): { appointmentId: number } | null {
    return item.category === 'FOLLOW_UP_TASK'
      || (item.category === 'LAB_RESULT_QUESTION' && this.auth.account()?.role !== 'DOCTOR')
      ? { appointmentId: item.appointmentId } : null;
  }
  protected actionLinkLabel(item: CareAction): string {
    return item.category === 'FOLLOW_UP_TASK' ? 'Open task'
      : item.category === 'LAB_RESULT_QUESTION'
        ? this.auth.account()?.role === 'DOCTOR' ? 'Respond to question' : 'View question'
        : item.category === 'MEDICATION_RECONCILIATION' ? 'Review medication'
          : item.category === 'PREVENTIVE_CARE' ? 'View item' : 'View referral';
  }
  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      const data = await firstValueFrom(forkJoin({
        appointments: this.api.get<Appointment[]>('/appointments'),
        doctors: this.api.get<Doctor[]>('/doctors'),
        notifications: this.api.get<Notification[]>('/notifications'),
        patientCare: this.auth.account()?.role === 'PATIENT'
          ? this.api.get<PatientCareOverview>('/care-overview') : of(null),
        doctorActionItems: this.auth.account()?.role === 'DOCTOR'
          ? this.api.get<CareAction[]>('/doctor/care-action-plan') : of([] as CareAction[]),
      }));
      this.appointments.set(data.appointments.sort((a, b) => b.startsAt.localeCompare(a.startsAt)));
      this.doctors.set(data.doctors);
      this.unread.set(data.notifications.filter(n => !n.readAt).length);
      this.patientCare.set(data.patientCare);
      this.doctorActionItems.set(data.doctorActionItems);
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }
}
