import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, from, switchMap, throwError } from 'rxjs';
import { AUTH_REQUEST_RETRIED, SKIP_AUTH_INTERCEPTOR } from './auth-context';
import { AuthService } from './auth.service';

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (request.context.get(SKIP_AUTH_INTERCEPTOR)) {
    return next(request);
  }

  const token = auth.token();
  const authenticated = request.url.startsWith('/api/') && !!token;
  const outgoing = authenticated ? request.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : request;
  return next(outgoing).pipe(catchError((error: unknown) => {
    if (!authenticated || request.context.get(AUTH_REQUEST_RETRIED)
        || !(error instanceof HttpErrorResponse) || error.status !== 401) {
      return throwError(() => error);
    }

    const retryWith = (accessToken: string) => next(request.clone({
      setHeaders: { Authorization: `Bearer ${accessToken}` },
      context: request.context.set(AUTH_REQUEST_RETRIED, true),
    }));
    const redirectToLogin = (failure: unknown) => {
      auth.clearLocalSession();
      const shareToken = window.history.state?.fhirShareToken;
      void router.navigate(['/login'], {
        queryParams: { expired: '1' },
        ...(typeof shareToken === 'string' ? { state: { fhirShareToken: shareToken } } : {}),
      });
      return throwError(() => failure);
    };
    const currentToken = auth.token();
    if (currentToken && currentToken !== token) {
      return retryWith(currentToken).pipe(catchError(redirectToLogin));
    }

    return from(auth.refreshSession()).pipe(
      switchMap(restored => {
        const refreshedToken = auth.token();
        if (!restored || !refreshedToken) {
          return throwError(() => error);
        }
        return retryWith(refreshedToken);
      }),
      catchError(redirectToLogin),
    );
  }));
};
