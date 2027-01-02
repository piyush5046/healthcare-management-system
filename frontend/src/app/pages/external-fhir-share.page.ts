import { CommonModule } from '@angular/common';
import { HttpHeaders } from '@angular/common/http';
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
        <p class="notice warning">This time-limited link is bound to the recipient email chosen by the patient.
          Email verification confirms control of that mailbox, not clinician identity. Do not use real patient data.</p>
        @if (loading()) { <div class="loading">Opening secure share…</div> }
        @if (error()) { <p class="notice error" role="alert">{{ error() }}</p> }
        @if (verificationReady() && !bundle()) {
          <p>Enter the six-digit code sent to the recipient email address selected by the patient.</p>
          @if (challengeMessage()) { <p class="notice" role="status">{{ challengeMessage() }}</p> }
          <form class="form-stack" (submit)="submitCode($event)">
            <label>Verification code
              <input name="verificationCode" type="text" inputmode="numeric" autocomplete="one-time-code"
                     pattern="[0-9]{6}" maxlength="6" required [value]="code" (input)="updateCode($event)">
            </label>
            <button class="button primary" type="submit" [disabled]="loading() || code.length !== 6">
              {{ loading() ? 'Verifying…' : 'Verify and open record' }}
            </button>
          </form>
          <button class="button subtle" type="button" (click)="requestCode()" [disabled]="loading()">
            Request or resend code
          </button>
        }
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
  protected readonly verificationReady = signal(false);
  protected readonly challengeMessage = signal('');
  protected code = '';
  private shareToken: string | null = null;

  ngOnInit(): void {
    const token = new URLSearchParams(window.location.hash.slice(1)).get('token');
    window.history.replaceState(null, '', `${window.location.pathname}${window.location.search}`);
    if (!token || token.length !== 43) {
      this.error.set('This sharing link is missing or invalid.');
      this.loading.set(false);
      return;
    }
    this.shareToken = token;
    void this.requestCode();
  }

  protected async requestCode(): Promise<void> {
    if (!this.shareToken) return;
    this.error.set('');
    this.challengeMessage.set('');
    this.loading.set(true);
    try {
      const challenge = await firstValueFrom(this.api.postWithoutAuth<{
        sent: boolean;
        codeExpiresAt: string | null;
        resendAvailableAt: string;
      }>(
        '/external/fhir-shares/challenge',
        {},
        new HttpHeaders({ 'X-FHIR-Share-Token': this.shareToken }),
      ));
      this.challengeMessage.set(challenge.sent
        ? 'A verification code was sent to the selected recipient email. It expires in 10 minutes.'
        : 'No new code was sent during the one-minute cooldown. Use your recent code, or wait before requesting another.');
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
      this.verificationReady.set(true);
    }
  }

  protected async verifyCode(): Promise<void> {
    if (!this.shareToken || !/^\d{6}$/.test(this.code)) return;
    this.error.set('');
    this.loading.set(true);
    try {
      const session = await firstValueFrom(this.api.postWithoutAuth<{ sessionToken: string }>(
        '/external/fhir-shares/verify',
        { code: this.code },
        new HttpHeaders({ 'X-FHIR-Share-Token': this.shareToken }),
      ));
      this.shareToken = null;
      const bundle = await firstValueFrom(this.api.postWithoutAuth<FhirBundle>(
        '/external/fhir-shares/access',
        {},
        new HttpHeaders({ 'X-FHIR-Share-Session': session.sessionToken }),
      ));
      this.bundle.set(bundle);
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  protected updateCode(event: Event): void {
    this.code = (event.target as HTMLInputElement).value;
  }

  protected submitCode(event: SubmitEvent): void {
    event.preventDefault();
    void this.verifyCode();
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
