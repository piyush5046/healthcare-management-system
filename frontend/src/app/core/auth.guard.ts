import { inject } from '@angular/core';
import { CanActivateFn, RedirectCommand, Router } from '@angular/router';
import { AuthService } from './auth.service';
import { Role } from './models';

export const authGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (auth.account()) return true;
  const restored = await auth.restoreSession();
  return restored ? true : router.createUrlTree(['/login']);
};

export const fhirShareAuthGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (auth.account()) return true;
  if (await auth.restoreSession()) return true;

  const shareToken = new URLSearchParams(window.location.hash.slice(1)).get('token');
  return new RedirectCommand(router.createUrlTree(['/login']), {
    state: shareToken ? { fhirShareToken: shareToken } : {},
  });
};

export function roleGuard(...roles: Role[]): CanActivateFn {
  return () => {
    const account = inject(AuthService).account();
    return account && roles.includes(account.role) ? true : inject(Router).createUrlTree(['/']);
  };
}
