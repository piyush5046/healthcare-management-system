import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { DoctorLabResultFollowUp } from '../core/models';

@Component({
  imports: [CommonModule, FormsModule, RouterLink],
  template: `
    <div class="page-heading"><div><div class="eyebrow">PATIENT FOLLOW-UP</div><h1>Lab result questions</h1><p>Review patient requests about published demo results and record a response.</p></div><button class="button secondary" type="button" (click)="load()" [disabled]="loading()">Refresh</button></div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    <section class="card">
      <div class="card-header"><div><div class="eyebrow">ASSIGNED-DOCTOR QUEUE</div><h2>Pending requests</h2></div><span class="count-pill">{{ requests().length }}</span></div>
      @if (loading()) { <div class="loading">Loading requests…</div> }
      @else if (requests().length === 0) { <div class="empty"><strong>No pending lab-result questions</strong><p>New requests from your patients will appear here.</p></div> }
      @for (request of requests(); track request.id) {
        <article class="detail-item">
          <strong>{{ request.testName }} · Patient #{{ request.patientId }}</strong>
          <p>Appointment #{{ request.appointmentId }} · Result published {{ request.resultedAt | date:'medium' }}</p>
          <p class="preserve-lines"><strong>Result</strong><br>{{ request.result }}</p>
          @if (request.patientMessage) { <p class="preserve-lines"><strong>Patient question</strong><br>{{ request.patientMessage }}</p> }
          <small>Requested {{ request.requestedAt | date:'medium' }}</small>
          <a class="text-link" [routerLink]="['/appointments']" [queryParams]="{ appointmentId: request.appointmentId }">Open appointment →</a>
          <form (ngSubmit)="respond(request)" class="form-stack">
            <label>Response<textarea [name]="'labResponse-' + request.id" required maxlength="2000" rows="3" [value]="responses[request.id] ?? ''" (input)="updateResponse(request.id, $event)" placeholder="Write a response for the patient"></textarea></label>
            <small class="form-help">Demo workflow only. Use synthetic information; responses are clinician-authored and are not automated interpretations.</small>
            <button class="button secondary" type="submit" [disabled]="!canRespond(request.id) || respondingId() !== null">Send response</button>
          </form>
        </article>
      }
    </section>
  `,
})
export class DoctorLabResultFollowUpsPage implements OnInit {
  private readonly api = inject(ApiService);
  protected readonly requests = signal<DoctorLabResultFollowUp[]>([]);
  protected readonly loading = signal(true);
  protected readonly respondingId = signal<number | null>(null);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected responses: Record<number, string> = {};

  ngOnInit(): void { void this.load(); }

  protected updateResponse(requestId: number, event: Event): void {
    if (event.target instanceof HTMLTextAreaElement) {
      this.responses[requestId] = event.target.value;
    }
  }

  protected canRespond(requestId: number): boolean {
    return Boolean(this.responses[requestId]?.trim());
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      this.requests.set(await firstValueFrom(
        this.api.get<DoctorLabResultFollowUp[]>('/doctor/lab-result-follow-up-queue'),
      ));
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.loading.set(false); }
  }

  protected async respond(request: DoctorLabResultFollowUp): Promise<void> {
    this.respondingId.set(request.id);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.put(
        `/doctor/lab-result-follow-up-requests/${request.id}/respond`,
        { response: this.responses[request.id] ?? '' },
      ));
      this.requests.update(items => items.filter(item => item.id !== request.id));
      delete this.responses[request.id];
      this.success.set('Response sent to the patient.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.respondingId.set(null); }
  }
}
