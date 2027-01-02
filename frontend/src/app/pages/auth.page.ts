import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { errorMessage } from '../core/api.service';

@Component({
  imports: [FormsModule],
  template: `
    <div class="auth-layout">
      <section class="auth-story">
        <div class="auth-brand"><span class="brand-mark">+</span><span>careline<small>HEALTHCARE DEMO</small></span></div>
        <div class="story-content"><div class="story-tag">A BETTER WAY TO CONNECT</div>
          <h1>Care, organized<br><em>around people.</em></h1>
          <p>One calm space to manage appointments, connect with doctors, and keep the details in order.</p>
          <div class="story-card"><span class="story-cross">✚</span><div><strong>Thoughtful care starts here.</strong><small>Explore a simpler healthcare workflow.</small></div></div>
        </div><div class="story-footer">A demonstration workspace · Synthetic data only</div>
      </section>
      <section class="auth-panel"><div class="auth-box">
        <div class="mobile-brand"><span class="brand-mark">+</span> careline</div>
        <div class="eyebrow">WELCOME TO CARELINE</div>
        <h2>{{ emailVerificationToken ? 'Verifying your email' : passwordResetToken ? 'Choose a new password' : requestingReset ? 'Reset your password' : registering ? 'Create your account' : 'Welcome back' }}</h2>
        <p>{{ emailVerificationToken ? 'Please wait while we verify your email address.' : passwordResetToken ? 'Choose a new password for your healthcare demo account.' : requestingReset ? 'Enter your email and we’ll send reset instructions if an account exists.' : registering ? 'Create a patient account to explore the demo.' : 'Sign in to your healthcare workspace.' }}</p>
        @if (expired) { <div class="notice warning" role="status">Your session has expired. Please sign in again.</div> }
        @if (passwordChanged) { <div class="notice success" role="status">Password changed. Your other sessions were signed out. Sign in with your new password.</div> }
        @if (passwordResetComplete) { <div class="notice success" role="status">Password reset. Sign in with your new password.</div> }
        @if (emailVerified) { <div class="notice success" role="status">Email verified. You can sign in now.</div> }
        @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
        @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
        @if (emailVerificationToken) {
          <div class="notice" role="status">{{ busy() ? 'Verifying your email…' : 'Verifying your email address…' }}</div>
          <p class="auth-switch"><button type="button" class="link-button" (click)="backToSignIn()">Return to sign in</button></p>
        } @else if (passwordResetToken) {
          <form #resetForm="ngForm" (ngSubmit)="resetPassword()" class="form-stack">
            <label>New password<input name="newPassword" type="password" autocomplete="new-password" required minlength="12" maxlength="72" [(ngModel)]="newPassword"></label>
            <label>Confirm new password<input name="confirmPassword" type="password" autocomplete="new-password" required minlength="12" maxlength="72" [(ngModel)]="confirmPassword"></label>
            @if (confirmPassword && newPassword !== confirmPassword) { <small class="notice error" role="alert">New passwords do not match.</small> }
            <small class="form-help">Use at least 12 characters and no more than 72 UTF-8 bytes.</small>
            <button class="button primary wide" type="submit" [disabled]="resetForm.invalid || busy() || newPassword !== confirmPassword">{{ busy() ? 'Please wait…' : 'Reset password' }} <span>→</span></button>
          </form>
          <p class="auth-switch"><button type="button" class="link-button" (click)="backToSignIn()">Return to sign in</button></p>
        } @else if (requestingReset) {
          <form #resetRequestForm="ngForm" (ngSubmit)="requestPasswordReset()" class="form-stack">
            <label>Email address<input name="email" type="email" placeholder="you@example.com" autocomplete="email" required email [(ngModel)]="email"></label>
            <button class="button primary wide" type="submit" [disabled]="resetRequestForm.invalid || busy()">{{ busy() ? 'Please wait…' : 'Send reset instructions' }} <span>→</span></button>
          </form>
          <p class="auth-switch"><button type="button" class="link-button" (click)="backToSignIn()">Return to sign in</button></p>
        } @else {
          <form #form="ngForm" (ngSubmit)="submit()" class="form-stack">
            <label>Email address<input name="email" type="email" placeholder="you@example.com" autocomplete="email" required email [(ngModel)]="email"></label>
            <label>Password<input name="password" type="password" placeholder="At least 12 characters" [attr.autocomplete]="registering ? 'new-password' : 'current-password'" required minlength="12" maxlength="72" [(ngModel)]="password"></label>
            @if (registering) { <small class="form-help">12–72 characters, up to 72 UTF-8 bytes.</small> }
            <button class="button primary wide" type="submit" [disabled]="form.invalid || busy()">{{ busy() ? 'Please wait…' : (registering ? 'Create patient account' : 'Sign in') }} <span>→</span></button>
          </form>
          <p class="auth-switch">{{ registering ? 'Already have an account?' : 'New to the demo?' }} <button type="button" class="link-button" (click)="toggle()">{{ registering ? 'Sign in' : 'Create a patient account' }}</button></p>
          @if (!registering) {
            <p class="auth-switch"><button type="button" class="link-button" (click)="requestEmailVerification()" [disabled]="!email.trim() || busy()">Resend verification email</button></p>
            <p class="auth-switch"><button type="button" class="link-button" (click)="showResetRequest()">Forgot password?</button></p>
          }
        }
        <div class="auth-safety"><strong>Demo environment</strong><br>Do not enter real patient information. This application is not production-ready.</div>
      </div></section>
    </div>
  `,
})
export class AuthPage {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  protected readonly expired = this.route.snapshot.queryParamMap.has('expired');
  protected readonly passwordChanged = this.route.snapshot.queryParamMap.has('passwordChanged');
  protected passwordResetComplete = this.route.snapshot.queryParamMap.has('passwordReset');
  protected readonly emailVerified = this.route.snapshot.queryParamMap.has('emailVerified');
  protected passwordResetToken = this.route.snapshot.queryParamMap.get('passwordResetToken') ?? '';
  protected emailVerificationToken = this.route.snapshot.queryParamMap.get('emailVerificationToken') ?? '';
  protected readonly fhirShareToken = typeof window.history.state?.fhirShareToken === 'string'
    ? window.history.state.fhirShareToken : '';
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected readonly busy = signal(false);
  protected registering = false;
  protected requestingReset = false;
  protected email = '';
  protected password = '';
  protected newPassword = '';
  protected confirmPassword = '';

  constructor() {
    if (this.fhirShareToken) {
      window.history.replaceState({ ...window.history.state, fhirShareToken: null }, '', window.location.href);
    }
    if (this.emailVerificationToken) {
      void this.verifyEmail();
    } else if (this.auth.account() && !this.passwordResetToken) {
      void this.router.navigate(
        this.fhirShareToken ? ['/shared/fhir'] : ['/'],
        this.fhirShareToken ? { state: { fhirShareToken: this.fhirShareToken } } : undefined,
      );
    }
  }

  protected toggle(): void {
    this.registering = !this.registering;
    this.error.set('');
    this.success.set('');
    this.password = '';
  }

  protected showResetRequest(): void {
    this.requestingReset = true;
    this.error.set('');
    this.success.set('');
  }

  protected backToSignIn(): void {
    this.requestingReset = false;
    this.passwordResetToken = '';
    this.emailVerificationToken = '';
    this.passwordResetComplete = false;
    this.newPassword = '';
    this.confirmPassword = '';
    this.error.set('');
    this.success.set('');
    void this.router.navigate(['/login']);
  }

  protected async requestEmailVerification(): Promise<void> {
    this.error.set('');
    this.success.set('');
    if (!this.email.trim()) {
      this.error.set('Enter your email address first.');
      return;
    }
    this.busy.set(true);
    try {
      await this.auth.requestEmailVerification(this.email.trim());
      this.success.set('If an unverified account exists for that email, verification instructions will be sent.');
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  protected async verifyEmail(): Promise<void> {
    this.error.set('');
    this.busy.set(true);
    try {
      await this.auth.verifyEmail(this.emailVerificationToken);
      this.emailVerificationToken = '';
      this.success.set('Email verified. You can sign in now.');
      await this.router.navigate(['/login'], { replaceUrl: true, queryParams: { emailVerified: '1' } });
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  protected async requestPasswordReset(): Promise<void> {
    this.error.set('');
    this.success.set('');
    this.busy.set(true);
    try {
      await this.auth.requestPasswordReset(this.email.trim());
      this.success.set('If an account exists for that email, reset instructions will be sent.');
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  protected async resetPassword(): Promise<void> {
    this.error.set('');
    if (this.newPassword.length < 12 || this.newPassword !== this.confirmPassword) {
      this.error.set('Enter matching new passwords with at least 12 characters.');
      return;
    }
    if (new TextEncoder().encode(this.newPassword).length > 72) {
      this.error.set('Password must be no more than 72 UTF-8 bytes.');
      return;
    }
    this.busy.set(true);
    try {
      await this.auth.resetPassword(this.passwordResetToken, this.newPassword);
      this.password = '';
      this.newPassword = '';
      this.confirmPassword = '';
      this.passwordResetToken = '';
      this.passwordResetComplete = true;
      await this.router.navigate(['/login'], { queryParams: { passwordReset: '1' } });
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  protected async submit(): Promise<void> {
    this.error.set('');
    this.success.set('');
    if (new TextEncoder().encode(this.password).length > 72) {
      this.error.set('Password must be no more than 72 UTF-8 bytes.');
      return;
    }
    this.busy.set(true);
    try {
      const credentials = { email: this.email.trim(), password: this.password };
      if (this.registering) {
        await this.auth.register(credentials);
        this.registering = false;
        this.password = '';
        this.success.set('Account created. Check your email to verify it before signing in.');
      } else {
        await this.auth.login(credentials);
        this.password = '';
        await this.router.navigate(
          this.fhirShareToken ? ['/shared/fhir'] : ['/'],
          this.fhirShareToken ? { state: { fhirShareToken: this.fhirShareToken } } : undefined,
        );
      }
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
