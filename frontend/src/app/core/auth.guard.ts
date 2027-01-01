import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';
import { Role } from './models';

export const authGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.account() ? true : inject(Router).createUrlTree(['/login']);
};

export function roleGuard(...roles: Role[]): CanActivateFn {
  return () => {
    const account = inject(AuthService).account();
    return account && roles.includes(account.role) ? true : inject(Router).createUrlTree(['/']);
  };
}
