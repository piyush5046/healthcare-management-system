import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';
import { Role } from './models';

export const authGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (auth.account()) return true;
  const restored = await auth.restoreSession();
  return restored ? true : router.createUrlTree(['/login']);
};

export function roleGuard(...roles: Role[]): CanActivateFn {
  return () => {
    const account = inject(AuthService).account();
    return account && roles.includes(account.role) ? true : inject(Router).createUrlTree(['/']);
  };
}
