import { Component, inject, OnInit, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { NotificationPreferences } from '../core/models';

@Component({
  template: `
    <div class="page-heading"><div><div class="eyebrow">YOUR ACCOUNT</div><h1>Notification preferences</h1><p>Choose how you receive appointment reminders.</p></div></div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    <section class="card narrow-card">
      <div class="card-header"><div><div class="eyebrow">APPOINTMENT REMINDERS</div><h2>Delivery options</h2></div></div>
      @if (loading()) { <div class="loading">Loading preferences…</div> } @else if (loaded()) {
        <p class="muted">Email reminders go to the email address on your account. Email delivery requires the server's SMTP configuration.</p>
        <form (submit)="save(); $event.preventDefault()" class="form-stack">
          <fieldset class="preference-group">
            <legend>24 hours before</legend>
            <label class="checkbox-label"><input type="checkbox" name="inApp24Hours" [checked]="preferences.inApp24Hours" (change)="setPreference('inApp24Hours', $event)" [disabled]="busy()"> In-app notification</label>
            <label class="checkbox-label"><input type="checkbox" name="email24Hours" [checked]="preferences.email24Hours" (change)="setPreference('email24Hours', $event)" [disabled]="busy()"> Email</label>
          </fieldset>
          <fieldset class="preference-group">
            <legend>1 hour before</legend>
            <label class="checkbox-label"><input type="checkbox" name="inApp1Hour" [checked]="preferences.inApp1Hour" (change)="setPreference('inApp1Hour', $event)" [disabled]="busy()"> In-app notification</label>
            <label class="checkbox-label"><input type="checkbox" name="email1Hour" [checked]="preferences.email1Hour" (change)="setPreference('email1Hour', $event)" [disabled]="busy()"> Email</label>
          </fieldset>
          <button class="button primary" type="submit" [disabled]="busy()">{{ busy() ? 'Saving…' : 'Save preferences' }}</button>
        </form>
      } @else {
        <button class="button secondary" type="button" (click)="load()">Retry loading preferences</button>
      }
    </section>
  `,
})
export class NotificationPreferencesPage implements OnInit {
  private readonly api = inject(ApiService);
  protected readonly loading = signal(true);
  protected readonly loaded = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected preferences: NotificationPreferences = {
    inApp24Hours: true, email24Hours: false, inApp1Hour: true, email1Hour: false,
  };

  ngOnInit(): void { void this.load(); }

  protected setPreference(key: keyof NotificationPreferences, event: Event): void {
    const input = event.currentTarget;
    if (input instanceof HTMLInputElement) this.preferences = { ...this.preferences, [key]: input.checked };
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      this.preferences = await firstValueFrom(this.api.get<NotificationPreferences>('/notification-preferences'));
      this.loaded.set(true);
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.loading.set(false); }
  }

  protected async save(): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      this.preferences = await firstValueFrom(this.api.put<NotificationPreferences>(
        '/notification-preferences', this.preferences,
      ));
      this.success.set('Notification preferences saved.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
}
