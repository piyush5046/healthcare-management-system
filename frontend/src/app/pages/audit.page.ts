import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { AuditEvent, AuditEventPage } from '../core/models';

interface AuditFilters {
  actorId: string;
  action: string;
  resourceType: string;
  resourceId: string;
  from: string;
  through: string;
}

const EMPTY_FILTERS: AuditFilters = {
  actorId: '',
  action: '',
  resourceType: '',
  resourceId: '',
  from: '',
  through: '',
};

@Component({
  imports: [CommonModule],
  template: `
    <div class="page-heading">
      <div>
        <div class="eyebrow">ADMINISTRATION</div>
        <h1>Audit events</h1>
        <p>Search recorded access and changes by actor, action, resource, or time.</p>
      </div>
      <button class="button secondary" type="button" (click)="load()" [disabled]="loading()">Refresh</button>
    </div>
    <div class="notice warning">
      Events contain identifiers and action metadata, not clinical content. This demo trail is not tamper-proof
      or a compliance solution.
    </div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    <form #filtersForm class="card audit-filter-grid"
          (submit)="search($event, actor.value, action.value, resourceType.value, resourceId.value, from.value, through.value)">
      <label>Actor ID<input #actor name="actorId" type="number" min="1" placeholder="Any actor"></label>
      <label>Action contains<input #action name="action" type="search" placeholder="e.g. MEDICAL_HISTORY_READ"></label>
      <label>Resource type contains<input #resourceType name="resourceType" type="search" placeholder="e.g. APPOINTMENT"></label>
      <label>Resource ID<input #resourceId name="resourceId" type="number" min="1" placeholder="Any resource"></label>
      <label>From<input #from name="from" type="datetime-local"></label>
      <label>Through<input #through name="through" type="datetime-local"></label>
      <div class="audit-filter-actions">
        <button class="button primary" type="submit" [disabled]="loading()">Search</button>
        <button class="button secondary" type="button" (click)="clearFilters(filtersForm)" [disabled]="loading()">Clear</button>
      </div>
    </form>
    <section class="card">
      <div class="card-header">
        <div><div class="eyebrow">ACTIVITY LOG</div><h2>Recorded events</h2></div>
        <span class="count-pill">{{ result()?.totalElements ?? 0 }} matching events</span>
      </div>
      @if (loading()) {
        <div class="loading">Loading events…</div>
      } @else if (result()?.content?.length === 0) {
        <div class="empty"><span class="empty-icon">◷</span><strong>No matching events</strong><p>Try changing or clearing the filters.</p></div>
      } @else {
        @for (event of result()?.content ?? []; track event.id) {
          <div class="list-row">
            <div class="list-avatar">◷</div>
            <div class="row-main">
              <strong>{{ label(event.action) }}</strong>
              <small>Actor #{{ event.actorId }} · {{ event.resourceType }} #{{ event.resourceId }}</small>
            </div>
            <span class="muted">{{ event.createdAt | date:'medium' }}</span>
          </div>
        }
        @if (result(); as page) {
          <div class="audit-pagination">
            <span class="muted">
              Showing {{ page.page * page.size + 1 }}–{{ page.page * page.size + page.content.length }}
              of {{ page.totalElements }}
            </span>
            <div>
              <button class="button secondary" type="button" (click)="load(page.page - 1)"
                      [disabled]="loading() || page.page === 0">Previous</button>
              <span class="muted"> Page {{ page.page + 1 }} of {{ page.totalPages }} </span>
              <button class="button secondary" type="button" (click)="load(page.page + 1)"
                      [disabled]="loading() || page.page + 1 >= page.totalPages">Next</button>
            </div>
          </div>
        }
      }
    </section>
  `,
})
export class AuditPage implements OnInit {
  private readonly api = inject(ApiService);
  private readonly pageSize = 25;
  private readonly filters = signal<AuditFilters>({ ...EMPTY_FILTERS });
  protected readonly result = signal<AuditEventPage | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal('');

  ngOnInit(): void { void this.load(0); }

  protected label(value: string): string { return value.toLowerCase().replaceAll('_', ' '); }

  protected async search(event: Event, actorId: string, action: string, resourceType: string,
                         resourceId: string, from: string, through: string): Promise<void> {
    event.preventDefault();
    this.filters.set({ actorId, action, resourceType, resourceId, from, through });
    await this.load(0);
  }

  protected async clearFilters(form: HTMLFormElement): Promise<void> {
    form.reset();
    this.filters.set({ ...EMPTY_FILTERS });
    await this.load(0);
  }

  protected async load(page = this.result()?.page ?? 0): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    const params = new URLSearchParams({ page: String(page), size: String(this.pageSize) });
    const filters = this.filters();
    if (filters.actorId) params.set('actorId', filters.actorId);
    if (filters.action.trim()) params.set('action', filters.action.trim());
    if (filters.resourceType.trim()) params.set('resourceType', filters.resourceType.trim());
    if (filters.resourceId) params.set('resourceId', filters.resourceId);
    if (filters.from) params.set('from', new Date(filters.from).toISOString());
    if (filters.through) params.set('through', new Date(filters.through).toISOString());
    try {
      this.result.set(await firstValueFrom(this.api.get<AuditEventPage>(`/audit-events?${params.toString()}`)));
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }
}
