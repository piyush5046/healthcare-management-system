import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { PatientMedicalHistory, PatientProfile } from '../core/models';

@Component({
  imports: [FormsModule],
  template: `
    <div class="page-heading"><div><div class="eyebrow">YOUR DETAILS</div><h1>My profile</h1><p>Manage your personal details and synthetic medical history for this demo workspace.</p></div></div>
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
    <section class="card narrow-card medical-history-card">
      <div class="eyebrow">HEALTH HISTORY</div><h2>Allergies and ongoing conditions</h2>
      <p class="notice warning">Use synthetic demo information only. Your assigned doctor can view this while you have an upcoming appointment.</p>
      @if (historyError()) { <div class="notice error" role="alert">{{ historyError() }}</div> }
      @if (historySuccess()) { <div class="notice success" role="status">{{ historySuccess() }}</div> }
      @if (loading()) { <div class="loading">Loading medical history…</div> } @else {
        <form #historyForm="ngForm" (ngSubmit)="saveMedicalHistory()" class="form-stack">
          <label>Allergies<textarea name="allergies" maxlength="2000" rows="3" [(ngModel)]="allergies" placeholder="List known allergies, or leave blank"></textarea></label>
          <label>Ongoing conditions<textarea name="conditions" maxlength="2000" rows="3" [(ngModel)]="conditions" placeholder="List ongoing conditions, or leave blank"></textarea></label>
          <small class="form-help">Each field is limited to 2000 characters. Leave a field blank to clear it.</small>
          <button class="button primary" type="submit" [disabled]="historyBusy()">{{ historyBusy() ? 'Saving…' : 'Save medical history' }}</button>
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
  protected readonly historyBusy = signal(false);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected readonly historyError = signal('');
  protected readonly historySuccess = signal('');
  protected name = '';
  protected phone = '';
  protected allergies = '';
  protected conditions = '';

  async ngOnInit(): Promise<void> {
    await Promise.all([this.loadProfile(), this.loadMedicalHistory()]);
    this.loading.set(false);
  }
  private async loadProfile(): Promise<void> {
    try {
      const profile = await firstValueFrom(this.api.get<PatientProfile>('/patients/me'));
      this.name = profile.name;
      this.phone = profile.phone ?? '';
    } catch (error: unknown) {
      if (!(error instanceof HttpErrorResponse && error.status === 404)) this.error.set(errorMessage(error));
    }
  }
  private async loadMedicalHistory(): Promise<void> {
    try {
      const history = await firstValueFrom(this.api.get<PatientMedicalHistory>('/patients/me/medical-history'));
      this.allergies = history.allergies ?? '';
      this.conditions = history.conditions ?? '';
    } catch (error: unknown) {
      this.historyError.set(errorMessage(error));
    }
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
  protected async saveMedicalHistory(): Promise<void> {
    this.historyBusy.set(true);
    this.historyError.set('');
    this.historySuccess.set('');
    try {
      const history = await firstValueFrom(this.api.put<PatientMedicalHistory>('/patients/me/medical-history', {
        allergies: this.allergies.trim() || null,
        conditions: this.conditions.trim() || null,
      }));
      this.allergies = history.allergies ?? '';
      this.conditions = history.conditions ?? '';
      this.historySuccess.set('Medical history saved.');
    } catch (error: unknown) {
      this.historyError.set(errorMessage(error));
    } finally {
      this.historyBusy.set(false);
    }
  }
}
