import { HttpClient, HttpContext, HttpHeaders } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { SKIP_AUTH_INTERCEPTOR } from './auth-context';
import { Account, Credentials, TokenResponse } from './models';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private accessToken: string | null = null;
  private refreshInFlight: Promise<boolean> | null = null;
  readonly account = signal<Account | null>(null);

  token(): string | null { return this.accessToken; }

  async register(credentials: Credentials): Promise<void> {
    await firstValueFrom(this.http.post<Account>('/api/auth/register', credentials));
  }

  async login(credentials: Credentials): Promise<void> {
    const context = new HttpContext().set(SKIP_AUTH_INTERCEPTOR, true);
    const result = await firstValueFrom(this.http.post<TokenResponse>('/api/auth/login', credentials, {
      withCredentials: true,
      context,
    }));
    const account = await firstValueFrom(this.http.get<Account>('/api/auth/me', {
      headers: new HttpHeaders({ Authorization: `Bearer ${result.accessToken}` }),
      withCredentials: true,
      context,
    }));
    this.accessToken = result.accessToken;
    this.account.set(account);
  }

  restoreSession(): Promise<boolean> {
    if (this.accessToken && this.account()) return Promise.resolve(true);
    return this.refreshSession();
  }

  refreshSession(): Promise<boolean> {
    if (!this.refreshInFlight) {
      this.refreshInFlight = this.rotateRefreshCookie().finally(() => {
        this.refreshInFlight = null;
      });
    }
    return this.refreshInFlight;
  }

  private rotateRefreshCookie(): Promise<boolean> {
    const locks = typeof navigator === 'undefined' ? undefined : navigator.locks;
    return locks
      ? locks.request('careline-auth-refresh', () => this.restoreSessionFromCookie())
      : this.restoreSessionFromCookie();
  }

  private async restoreSessionFromCookie(): Promise<boolean> {
    const context = new HttpContext().set(SKIP_AUTH_INTERCEPTOR, true);
    try {
      const result = await firstValueFrom(this.http.post<TokenResponse | null>('/api/auth/refresh', {}, {
        withCredentials: true,
        context,
      }));
      if (!result) {
        this.clearLocalSession();
        return false;
      }
      const account = await firstValueFrom(this.http.get<Account>('/api/auth/me', {
        headers: new HttpHeaders({ Authorization: `Bearer ${result.accessToken}` }),
        withCredentials: true,
        context,
      }));
      this.accessToken = result.accessToken;
      this.account.set(account);
      return true;
    } catch (error) {
      this.clearLocalSession();
      throw error;
    }
  }

  async logout(): Promise<void> {
    this.clearLocalSession();
    const context = new HttpContext().set(SKIP_AUTH_INTERCEPTOR, true);
    await firstValueFrom(this.http.post<void>('/api/auth/logout', {}, {
      withCredentials: true,
      context,
    }));
  }

  async changePassword(currentPassword: string, newPassword: string): Promise<void> {
    await firstValueFrom(this.http.post<void>('/api/auth/change-password', { currentPassword, newPassword }));
    this.clearLocalSession();
  }

  async requestPasswordReset(email: string): Promise<void> {
    await firstValueFrom(this.http.post<void>('/api/auth/password-reset-requests', { email }));
  }

  async resetPassword(token: string, newPassword: string): Promise<void> {
    await firstValueFrom(this.http.post<void>('/api/auth/password-resets', { token, newPassword }));
    this.clearLocalSession();
  }

  async requestEmailVerification(email: string): Promise<void> {
    await firstValueFrom(this.http.post<void>('/api/auth/email-verification-requests', { email }));
  }

  async reloadAccount(): Promise<void> {
    const account = await firstValueFrom(this.http.get<Account>('/api/auth/me'));
    if (this.account()?.id === account.id) this.account.set(account);
  }

  async verifyEmail(token: string): Promise<void> {
    await firstValueFrom(this.http.post<void>('/api/auth/email-verifications', { token }));
  }

  async acceptDoctorInvitation(token: string, password: string): Promise<void> {
    const context = new HttpContext().set(SKIP_AUTH_INTERCEPTOR, true);
    await firstValueFrom(this.http.post<void>('/api/auth/doctor-invitations/accept', { token, password }, { context }));
  }

  clearLocalSession(): void {
    this.accessToken = null;
    this.account.set(null);
  }
}
