import { HttpClient, HttpContext, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { SKIP_AUTH_INTERCEPTOR } from './auth-context';

@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);

  get<T>(path: string): Observable<T> { return this.http.get<T>(`/api${path}`); }
  post<T>(path: string, body: unknown, headers?: HttpHeaders): Observable<T> {
    return this.http.post<T>(`/api${path}`, body, headers ? { headers } : {});
  }
  postWithoutAuth<T>(path: string, body: unknown, headers: HttpHeaders): Observable<T> {
    return this.http.post<T>(`/api${path}`, body, {
      headers,
      context: new HttpContext().set(SKIP_AUTH_INTERCEPTOR, true),
    });
  }
  put<T>(path: string, body: unknown): Observable<T> { return this.http.put<T>(`/api${path}`, body); }
  patch<T>(path: string, body: unknown = {}): Observable<T> { return this.http.patch<T>(`/api${path}`, body); }
  delete<T>(path: string): Observable<T> { return this.http.delete<T>(`/api${path}`); }
}

export function errorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    switch (error.status) {
      case 0: return 'Cannot reach the backend. Check that it is running.';
      case 400: return 'Please check the information you entered and try again.';
      case 401: return 'Your credentials are invalid or your session has expired.';
      case 403: return 'You do not have permission to perform this action.';
      case 404: return 'The requested item was not found.';
      case 409: return 'This action conflicts with the current state or an existing record.';
      case 429: return error.error?.message
        ?? 'The request limit was reached. Wait before trying again or ask the patient to create a new share.';
    }
  }
  return 'Something went wrong. Please try again.';
}
