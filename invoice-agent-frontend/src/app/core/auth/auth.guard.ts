import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService, Role } from './auth.service';

/**
 * A guard factory: roleGuard(['APPROVER']) returns a CanActivateFn that only lets
 * the route load if the logged-in user's role is in the allowed list. Used in
 * app.routes.ts to keep the Upload page UPLOADER/APPROVER-reachable but the
 * Review Queue APPROVER-only, matching the backend's own authorization rules.
 */
export function roleGuard(allowedRoles: Role[]): CanActivateFn {
  return () => {
    const auth = inject(AuthService);
    const router = inject(Router);
    const user = auth.currentUser();
    if (user && allowedRoles.includes(user.role)) {
      return true;
    }
    router.navigateByUrl('/login');
    return false;
  };
}
