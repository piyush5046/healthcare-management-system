import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting, TestRequest } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from './auth.service';
import { authInterceptor } from './auth.interceptor';

describe('demo authentication', () => {
  let auth: AuthService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting()],
    });
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function signIn(): Promise<void> {
    const pending = auth.login({ email: 'demo@example.test', password: 'synthetic-password' });
    http.expectOne('/api/auth/login').flush({ accessToken: 'demo-token', tokenType: 'Bearer', expiresIn: 900 });
    await Promise.resolve();
    const me = http.expectOne('/api/auth/me');
    expect(me.request.headers.get('Authorization')).toBe('Bearer demo-token');
    expect(auth.token()).toBeNull();
    me.flush({ id: 1, email: 'demo@example.test', role: 'PATIENT', emailVerified: true });
    await pending;
  }

  it('only establishes a session after fetching the account and revokes it on logout', async () => {
    await signIn();
    expect(auth.account()?.role).toBe('PATIENT');
    expect(auth.token()).toBe('demo-token');
    const pending = auth.logout();
    const logout = http.expectOne('/api/auth/logout');
    expect(logout.request.withCredentials).toBe(true);
    expect(logout.request.headers.has('Authorization')).toBe(false);
    expect(auth.account()).toBeNull();
    expect(auth.token()).toBeNull();
    logout.flush(null);
    await pending;
  });

  it('restores a session by rotating the HttpOnly refresh cookie', async () => {
    const pending = auth.restoreSession();
    const refresh = http.expectOne('/api/auth/refresh');
    expect(refresh.request.withCredentials).toBe(true);
    expect(refresh.request.headers.has('Authorization')).toBe(false);
    refresh.flush({ accessToken: 'restored-token', tokenType: 'Bearer', expiresIn: 900 });
    await Promise.resolve();
    const me = http.expectOne('/api/auth/me');
    expect(me.request.headers.get('Authorization')).toBe('Bearer restored-token');
    me.flush({ id: 2, email: 'restored@example.test', role: 'PATIENT' });
    await expect(pending).resolves.toBe(true);
    expect(auth.token()).toBe('restored-token');
    expect(auth.account()?.email).toBe('restored@example.test');
  });

  it('treats a missing refresh cookie as a signed-out session', async () => {
    const pending = auth.restoreSession();
    http.expectOne('/api/auth/refresh').flush(null, { status: 204, statusText: 'No Content' });
    await expect(pending).resolves.toBe(false);
    expect(auth.account()).toBeNull();
    expect(auth.token()).toBeNull();
  });

  it('changes the password with the active token and clears the local session on success', async () => {
    await signIn();
    const pending = auth.changePassword('current-password-123', 'new-password-456');
    const request = http.expectOne('/api/auth/change-password');
    expect(request.request.method).toBe('POST');
    expect(request.request.headers.get('Authorization')).toBe('Bearer demo-token');
    expect(request.request.body).toEqual({
      currentPassword: 'current-password-123',
      newPassword: 'new-password-456',
    });
    request.flush(null);
    await pending;
    expect(auth.account()).toBeNull();
    expect(auth.token()).toBeNull();
  });

  it('keeps the session when the password change is rejected', async () => {
    await signIn();
    const pending = auth.changePassword('incorrect-current', 'new-password-456');
    const failure = expect(pending).rejects.toMatchObject({ status: 400 });
    http.expectOne('/api/auth/change-password').flush({}, { status: 400, statusText: 'Bad Request' });
    await failure;
    expect(auth.account()?.email).toBe('demo@example.test');
    expect(auth.token()).toBe('demo-token');
  });

  it('requests a recovery email and redeems a reset token', async () => {
    const request = auth.requestPasswordReset('demo@example.test');
    const resetRequest = http.expectOne('/api/auth/password-reset-requests');
    expect(resetRequest.request.body).toEqual({ email: 'demo@example.test' });
    expect(resetRequest.request.headers.has('Authorization')).toBe(false);
    resetRequest.flush({ message: 'If an account exists for that email, reset instructions will be sent.' });
    await request;

    const reset = auth.resetPassword('single-use-token', 'recovered-password-456');
    const completion = http.expectOne('/api/auth/password-resets');
    expect(completion.request.body).toEqual({ token: 'single-use-token', newPassword: 'recovered-password-456' });
    completion.flush(null);
    await reset;
  });

  it('requests email verification and redeems a verification token without authentication', async () => {
    const request = auth.requestEmailVerification('demo@example.test');
    const verificationRequest = http.expectOne('/api/auth/email-verification-requests');
    expect(verificationRequest.request.body).toEqual({ email: 'demo@example.test' });
    expect(verificationRequest.request.headers.has('Authorization')).toBe(false);
    verificationRequest.flush({ message: 'If an unverified account exists for that email, verification instructions will be sent.' });
    await request;

    const verification = auth.verifyEmail('single-use-token');
    const completion = http.expectOne('/api/auth/email-verifications');
    expect(completion.request.body).toEqual({ token: 'single-use-token' });
    expect(completion.request.headers.has('Authorization')).toBe(false);
    completion.flush(null);
    await verification;
  });

  it('refreshes the signed-in account verification status', async () => {
    await signIn();
    const pending = auth.reloadAccount();
    const request = http.expectOne('/api/auth/me');
    expect(request.request.headers.get('Authorization')).toBe('Bearer demo-token');
    request.flush({ id: 1, email: 'demo@example.test', role: 'PATIENT', emailVerified: false });
    await pending;
    expect(auth.account()?.emailVerified).toBe(false);
  });

  it('renews an expired access token and retries the API request once', async () => {
    await signIn();
    const client = TestBed.inject(HttpClient);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const refreshSession = vi.spyOn(auth, 'refreshSession');
    const external = firstValueFrom(client.get('https://example.test/other'));
    const externalRequest = http.expectOne('https://example.test/other');
    expect(externalRequest.request.headers.has('Authorization')).toBe(false);
    externalRequest.flush({});
    await external;

    const pending = firstValueFrom(client.get('/api/appointments'));
    const request = http.expectOne('/api/appointments');
    expect(request.request.headers.get('Authorization')).toBe('Bearer demo-token');
    request.flush({}, { status: 401, statusText: 'Unauthorized' });

    expect(refreshSession).toHaveBeenCalled();
    await Promise.resolve();
    const refresh = http.expectOne('/api/auth/refresh');
    refresh.flush({ accessToken: 'renewed-token', tokenType: 'Bearer', expiresIn: 900 });
    await Promise.resolve();
    const me = http.expectOne('/api/auth/me');
    expect(me.request.headers.get('Authorization')).toBe('Bearer renewed-token');
    me.flush({ id: 1, email: 'demo@example.test', role: 'PATIENT' });
    let retry: TestRequest | undefined;
    await vi.waitFor(() => {
      retry = http.expectOne('/api/appointments');
    });
    if (!retry) throw new Error('Expected the original request to be retried');
    expect(retry.request.headers.get('Authorization')).toBe('Bearer renewed-token');
    retry.flush([]);
    await pending;
    expect(auth.account()?.email).toBe('demo@example.test');
    expect(auth.token()).toBe('renewed-token');
    expect(navigate).not.toHaveBeenCalled();
  });

  it('clears expired sessions when no refresh token is available', async () => {
    await signIn();
    const client = TestBed.inject(HttpClient);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const pending = firstValueFrom(client.get('/api/appointments'));
    const failure = expect(pending).rejects.toMatchObject({ status: 401 });
    http.expectOne('/api/appointments').flush({}, { status: 401, statusText: 'Unauthorized' });
    await Promise.resolve();
    http.expectOne('/api/auth/refresh').flush(null, { status: 204, statusText: 'No Content' });
    await failure;
    expect(auth.account()).toBeNull();
    expect(auth.token()).toBeNull();
    expect(navigate).toHaveBeenCalledWith(['/login'], { queryParams: { expired: '1' } });
  });

  it('does not retain a token when account lookup fails', async () => {
    const pending = auth.login({ email: 'demo@example.test', password: 'synthetic-password' });
    const failure = expect(pending).rejects.toMatchObject({ status: 401 });
    http.expectOne('/api/auth/login').flush({ accessToken: 'bad-token', tokenType: 'Bearer', expiresIn: 900 });
    await Promise.resolve();
    http.expectOne('/api/auth/me').flush({}, { status: 401, statusText: 'Unauthorized' });
    await failure;
    expect(auth.token()).toBeNull();
    expect(auth.account()).toBeNull();
  });
});
