import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { AuthService } from './auth.service';

/**
 * A "functional" interceptor - Angular 15+'s replacement for class-based
 * HttpInterceptor. Registered once in app.config.ts via provideHttpClient(withInterceptors([...])),
 * it then runs for every HttpClient request the app makes, attaching the stored
 * Basic auth header so individual services (InvoiceService) never have to.
 */
export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const auth = inject(AuthService);
  const header = auth.authorizationHeader;
  if (!header) {
    return next(request);
  }
  return next(request.clone({ setHeaders: { Authorization: header } }));
};
