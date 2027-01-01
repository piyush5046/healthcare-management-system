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
        <h2>{{ registering ? 'Create your account' : 'Welcome back' }}</h2>
        <p>{{ registering ? 'Create a patient account to explore the demo.' : 'Sign in to your healthcare workspace.' }}</p>
        @if (expired) { <div class="notice warning" role="status">Your session has expired. Please sign in again.</div> }
        @if (passwordChanged) { <div class="notice success" role="status">Password changed. Your other sessions were signed out. Sign in with your new password.</div> }
        @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
        @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
        <form #form="ngForm" (ngSubmit)="submit()" class="form-stack">
          <label>Email address<input name="email" type="email" placeholder="you@example.com" autocomplete="email" required email [(ngModel)]="email"></label>
          <label>Password<input name="password" type="password" placeholder="At least 12 characters" [attr.autocomplete]="registering ? 'new-password' : 'current-password'" required minlength="12" maxlength="72" [(ngModel)]="password"></label>
          @if (registering) { <small class="form-help">12–72 characters, up to 72 UTF-8 bytes.</small> }
          <button class="button primary wide" type="submit" [disabled]="form.invalid || busy()">{{ busy() ? 'Please wait…' : (registering ? 'Create patient account' : 'Sign in') }} <span>→</span></button>
        </form>
        <p class="auth-switch">{{ registering ? 'Already have an account?' : 'New to the demo?' }} <button type="button" class="link-button" (click)="toggle()">{{ registering ? 'Sign in' : 'Create a patient account' }}</button></p>
        <div class="auth-safety"><strong>Demo environment</strong><br>Do not enter real patient information. This application is not production-ready.</div>
      </div></section>
    </div>
  `,
})
export class AuthPage {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  protected readonly expired = inject(ActivatedRoute).snapshot.queryParamMap.has('expired');
  protected readonly passwordChanged = inject(ActivatedRoute).snapshot.queryParamMap.has('passwordChanged');
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected readonly busy = signal(false);
  protected registering = false;
  protected email = '';
  protected password = '';

  constructor() {
    if (this.auth.account()) void this.router.navigateByUrl('/');
  }

  protected toggle(): void {
    this.registering = !this.registering;
    this.error.set('');
    this.success.set('');
    this.password = '';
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
        this.success.set('Account created. You can now sign in.');
      } else {
        await this.auth.login(credentials);
        this.password = '';
        await this.router.navigateByUrl('/');
      }
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
