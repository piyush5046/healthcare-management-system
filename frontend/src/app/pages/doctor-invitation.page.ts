import { Component, OnInit, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { errorMessage } from '../core/api.service';

@Component({
  imports: [FormsModule, RouterLink],
  template: `
    <main class="auth-page">
      <section class="card narrow-card">
        <div class="eyebrow">DOCTOR INVITATION</div><h1>Activate your account</h1>
        <p>Set your own password to verify your email and activate your demo doctor account.
          This does not verify professional licensure. Do not use real patient data.</p>
        @if (error()) { <p class="notice error" role="alert">{{ error() }}</p> }
        @if (complete()) {
          <p class="notice success" role="status">Account activated. Sign in with your new password.</p>
          <p>If another account is signed in, sign out before signing in as the doctor.</p>
          <a routerLink="/login">Go to sign in</a>
        } @else if (token) {
          <form #form="ngForm" (ngSubmit)="accept()" class="form-stack">
            <label>New password<input name="password" type="password" autocomplete="new-password"
              required minlength="12" maxlength="72" [(ngModel)]="password"></label>
            <label>Confirm password<input name="confirmPassword" type="password" autocomplete="new-password"
              required minlength="12" maxlength="72" [(ngModel)]="confirmPassword"></label>
            @if (confirmPassword && password !== confirmPassword) {
              <small class="notice error" role="alert">Passwords do not match.</small>
            }
            <small class="form-help">Use at least 12 characters and no more than 72 UTF-8 bytes.</small>
            <button class="button primary" type="submit"
              [disabled]="form.invalid || busy() || password !== confirmPassword">
              {{ busy() ? 'Activating…' : 'Activate account' }}
            </button>
          </form>
        }
      </section>
    </main>
  `,
})
export class DoctorInvitationPage implements OnInit {
  private readonly auth = inject(AuthService);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly complete = signal(false);
  protected token = '';
  protected password = '';
  protected confirmPassword = '';

  ngOnInit(): void {
    this.token = new URLSearchParams(window.location.hash.slice(1)).get('token') ?? '';
    window.history.replaceState(window.history.state, '', `${window.location.pathname}${window.location.search}`);
    if (this.token.length !== 43) {
      this.token = '';
      this.error.set('This invitation link is missing or invalid. Ask an administrator to resend it.');
    }
  }

  protected async accept(): Promise<void> {
    this.error.set('');
    if (this.password.length < 12 || this.password !== this.confirmPassword
        || new TextEncoder().encode(this.password).length > 72) {
      this.error.set('Enter matching passwords with at least 12 characters and at most 72 UTF-8 bytes.');
      return;
    }
    this.busy.set(true);
    try {
      await this.auth.acceptDoctorInvitation(this.token, this.password);
      this.token = '';
      this.password = '';
      this.confirmPassword = '';
      this.complete.set(true);
    } catch (error: unknown) {
      this.error.set(error instanceof HttpErrorResponse && error.status === 400
        ? 'This invitation is invalid, expired or revoked. Ask an administrator to resend it.'
        : errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
