import { HttpClient, HttpHeaders } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { Account, Credentials, TokenResponse } from './models';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private accessToken: string | null = null;
  readonly account = signal<Account | null>(null);

  token(): string | null { return this.accessToken; }

  async register(credentials: Credentials): Promise<void> {
    await firstValueFrom(this.http.post<Account>('/api/auth/register', credentials));
  }

  async login(credentials: Credentials): Promise<void> {
    const result = await firstValueFrom(this.http.post<TokenResponse>('/api/auth/login', credentials));
    const account = await firstValueFrom(this.http.get<Account>('/api/auth/me', {
      headers: new HttpHeaders({ Authorization: `Bearer ${result.accessToken}` }),
    }));
    this.accessToken = result.accessToken;
    this.account.set(account);
  }

  async changePassword(currentPassword: string, newPassword: string): Promise<void> {
    await firstValueFrom(this.http.post<void>('/api/auth/change-password', { currentPassword, newPassword }));
    this.logout();
  }

  async requestPasswordReset(email: string): Promise<void> {
    await firstValueFrom(this.http.post<void>('/api/auth/password-reset-requests', { email }));
  }

  async resetPassword(token: string, newPassword: string): Promise<void> {
    await firstValueFrom(this.http.post<void>('/api/auth/password-resets', { token, newPassword }));
    this.logout();
  }

  async requestEmailVerification(email: string): Promise<void> {
    await firstValueFrom(this.http.post<void>('/api/auth/email-verification-requests', { email }));
  }

  async verifyEmail(token: string): Promise<void> {
    await firstValueFrom(this.http.post<void>('/api/auth/email-verifications', { token }));
  }

  logout(): void {
    this.accessToken = null;
    this.account.set(null);
  }
}
