import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { PatientProfile } from '../core/models';

@Component({
  imports: [FormsModule],
  template: `
    <div class="page-heading"><div><div class="eyebrow">YOUR DETAILS</div><h1>My profile</h1><p>Manage your details for this demo workspace.</p></div></div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    <section class="card narrow-card"><div class="profile-heading"><div class="profile-avatar">{{ (auth.account()?.email || 'P').charAt(0).toUpperCase() }}</div><div><h2>Personal details</h2><p class="muted">{{ auth.account()?.email }}</p></div></div>
      @if (loading()) { <div class="loading">Loading profile…</div> } @else {
        <form #profileForm="ngForm" (ngSubmit)="save()" class="form-stack">
          <label>Full name<input name="name" required maxlength="120" [(ngModel)]="name" placeholder="Demo Patient"></label>
          <label>Phone number <span class="optional">Optional</span><input name="phone" type="tel" maxlength="30" [(ngModel)]="phone" placeholder="555-0101"></label>
          <button class="button primary" type="submit" [disabled]="profileForm.invalid || busy()">{{ busy() ? 'Saving…' : 'Save changes' }}</button>
        </form>
      }
    </section>
  `,
})
export class ProfilePage implements OnInit {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(ApiService);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected name = '';
  protected phone = '';

  async ngOnInit(): Promise<void> {
    try {
      const profile = await firstValueFrom(this.api.get<PatientProfile>('/patients/me'));
      this.name = profile.name;
      this.phone = profile.phone ?? '';
    } catch (error: unknown) {
      if (!(error instanceof HttpErrorResponse && error.status === 404)) this.error.set(errorMessage(error));
    } finally { this.loading.set(false); }
  }
  protected async save(): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.put<PatientProfile>('/patients/me', { name: this.name.trim(), phone: this.phone || null }));
      this.success.set('Profile saved.');
    } catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.busy.set(false); }
  }
}
