import { CommonModule } from '@angular/common';
import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { Component, OnInit, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { FhirBundle } from '../core/models';

@Component({
  imports: [CommonModule],
  template: `
    <main class="auth-page">
      <section class="card narrow-card">
        <div class="eyebrow">PATIENT-CONTROLLED SHARE</div>
        <h1>Shared FHIR R4 record</h1>
        <p class="notice warning">Access requires the active doctor account with a verified email matching the address
          selected by the patient. This account check does not verify professional licensure. Do not use real patient data.</p>
        @if (loading()) { <div class="loading">Opening secure share…</div> }
        @if (error()) { <p class="notice error" role="alert">{{ error() }}</p> }
        @if (bundle(); as sharedBundle) {
          <p>{{ sharedBundle.entry.length }} FHIR resources are available in this share.</p>
          <button class="button primary" type="button" (click)="download()">Download FHIR R4 JSON</button>
        }
      </section>
    </main>
  `,
})
export class ExternalFhirSharePage implements OnInit {
  private readonly api = inject(ApiService);
  protected readonly loading = signal(true);
  protected readonly error = signal('');
  protected readonly bundle = signal<FhirBundle | null>(null);
  private shareToken: string | null = null;

  ngOnInit(): void {
    const stateToken = typeof window.history.state?.fhirShareToken === 'string'
      ? window.history.state.fhirShareToken : null;
    const token = stateToken ?? new URLSearchParams(window.location.hash.slice(1)).get('token');
    window.history.replaceState({ ...window.history.state, fhirShareToken: token }, '',
      `${window.location.pathname}${window.location.search}`);
    if (!token || token.length !== 43) {
      this.error.set('This sharing link is missing or invalid.');
      this.loading.set(false);
      return;
    }
    this.shareToken = token;
    void this.openShare(token);
  }

  private async openShare(token: string): Promise<void> {
    this.error.set('');
    try {
      const bundle = await firstValueFrom(this.api.post<FhirBundle>(
        '/external/fhir-shares/access',
        {},
        new HttpHeaders({ 'X-FHIR-Share-Token': token }),
      ));
      this.bundle.set(bundle);
      this.clearShareTokenFromHistory();
    } catch (error: unknown) {
      this.error.set(error instanceof HttpErrorResponse && error.status === 403
        ? 'This share is restricted to the email-verified doctor account selected by the patient.'
        : errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  private clearShareTokenFromHistory(): void {
    window.history.replaceState({ ...window.history.state, fhirShareToken: null }, '',
      `${window.location.pathname}${window.location.search}`);
  }

  protected download(): void {
    const bundle = this.bundle();
    if (!bundle) return;
    const objectUrl = URL.createObjectURL(new Blob([JSON.stringify(bundle, null, 2)], {
      type: 'application/fhir+json;charset=utf-8',
    }));
    const link = document.createElement('a');
    link.href = objectUrl;
    link.download = `shared-health-record-fhir-r4-${new Date().toISOString().slice(0, 10)}.json`;
    document.body.append(link);
    try {
      link.click();
    } finally {
      link.remove();
      URL.revokeObjectURL(objectUrl);
    }
  }
}
