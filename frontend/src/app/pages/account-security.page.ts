import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { errorMessage } from '../core/api.service';

@Component({
  imports: [FormsModule],
  template: `
    <div class="page-heading"><div><div class="eyebrow">YOUR ACCOUNT</div><h1>Account security</h1><p>Change your password and sign out other active sessions.</p></div></div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (auth.account()?.role === 'DOCTOR') {
      <section class="card narrow-card">
        <div class="eyebrow">EMAIL OWNERSHIP</div><h2>Doctor email verification</h2>
        <p>Verify your account email before opening patient FHIR shares. Email verification does not verify licensure.</p>
        @if (verificationLoading()) { <p>Checking verification status…</p> }
        @else if (verificationError()) { <p class="notice error" role="alert">{{ verificationError() }}</p> }
        @else if (auth.account()?.emailVerified) { <p class="notice success">Your account email is verified.</p> }
        @else { <p class="notice warning">Your account email has not been verified.</p> }
        @if (verificationMessage()) { <p class="notice success" role="status">{{ verificationMessage() }}</p> }
        <button class="button subtle" type="button" (click)="requestVerification()" [disabled]="verificationBusy()">
          Send verification email
        </button>
        <button class="button subtle" type="button" (click)="refreshVerification()" [disabled]="verificationLoading()">
          Refresh verification status
        </button>
      </section>
    }
    <section class="card narrow-card">
      <div class="eyebrow">PASSWORD</div><h2>Change password</h2>
      <p class="muted">Changing your password signs out every active session, including this one.</p>
      <form #passwordForm="ngForm" (ngSubmit)="changePassword()" class="form-stack">
        <label>Current password<input name="currentPassword" type="password" required maxlength="72" autocomplete="current-password" [(ngModel)]="currentPassword"></label>
        <label>New password<input name="newPassword" type="password" required minlength="12" maxlength="72" autocomplete="new-password" [(ngModel)]="newPassword"></label>
        <label>Confirm new password<input name="confirmPassword" type="password" required minlength="12" maxlength="72" autocomplete="new-password" [(ngModel)]="confirmPassword"></label>
        @if (confirmPassword && newPassword !== confirmPassword) { <small class="notice error" role="alert">New passwords do not match.</small> }
        <small class="form-help">Use at least 12 characters and no more than 72 UTF-8 bytes.</small>
        <button class="button primary" type="submit" [disabled]="passwordForm.invalid || busy() || newPassword !== confirmPassword">{{ busy() ? 'Changing password…' : 'Change password' }}</button>
      </form>
    </section>
  `,
})
export class AccountSecurityPage implements OnInit {
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly verificationBusy = signal(false);
  protected readonly verificationLoading = signal(false);
  protected readonly verificationError = signal('');
  protected readonly verificationMessage = signal('');
  protected currentPassword = '';
  protected newPassword = '';
  protected confirmPassword = '';

  ngOnInit(): void {
    if (this.auth.account()?.role === 'DOCTOR') void this.refreshVerification();
  }

  protected async refreshVerification(): Promise<void> {
    this.verificationLoading.set(true);
    this.verificationError.set('');
    try {
      await this.auth.reloadAccount();
    } catch (error: unknown) {
      this.verificationError.set(errorMessage(error));
    } finally {
      this.verificationLoading.set(false);
    }
  }

  protected async requestVerification(): Promise<void> {
    const account = this.auth.account();
    if (!account || account.role !== 'DOCTOR') return;
    this.verificationBusy.set(true);
    this.verificationError.set('');
    this.verificationMessage.set('');
    try {
      await this.auth.requestEmailVerification(account.email);
      this.verificationMessage.set('If your account is unverified, verification instructions will be sent.');
    } catch (error: unknown) {
      this.verificationError.set(errorMessage(error));
    } finally {
      this.verificationBusy.set(false);
    }
  }

  protected async changePassword(): Promise<void> {
    this.error.set('');
    if (!this.currentPassword || this.newPassword.length < 12
        || this.newPassword !== this.confirmPassword) {
      this.error.set('Enter your current password and make sure the new passwords match.');
      return;
    }
    if (new TextEncoder().encode(this.newPassword).length > 72) {
      this.error.set('New password must be no more than 72 UTF-8 bytes.');
      return;
    }
    this.busy.set(true);
    try {
      await this.auth.changePassword(this.currentPassword, this.newPassword);
      await this.router.navigate(['/login'], { queryParams: { passwordChanged: '1' } });
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
