import { HttpClient } from '@angular/common/http';
import { Injectable, signal } from '@angular/core';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';

export type Role = 'UPLOADER' | 'APPROVER';

export interface CurrentUser {
  username: string;
  role: Role;
}

/**
 * The backend uses HTTP Basic auth, which has no dedicated "login" request of its
 * own - the browser just resends the Authorization header on every call. So "login"
 * here means: encode the credentials, try them against GET /api/auth/me, and only
 * keep them (in memory - a `signal`, not localStorage) if the backend accepts them.
 * A page refresh loses this and returns to /login, which is fine for this scope.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private encodedCredentials: string | null = null;
  readonly currentUser = signal<CurrentUser | null>(null);

  constructor(private http: HttpClient, private router: Router) {}

  get authorizationHeader(): string | null {
    return this.encodedCredentials ? `Basic ${this.encodedCredentials}` : null;
  }

  async login(username: string, password: string): Promise<void> {
    const encoded = btoa(`${username}:${password}`);
    try {
      const user = await firstValueFrom(
        this.http.get<CurrentUser>(`${environment.apiUrl}/api/auth/me`, {
          headers: { Authorization: `Basic ${encoded}` }
        })
      );
      this.encodedCredentials = encoded;
      this.currentUser.set(user);
      this.router.navigateByUrl(user.role === 'APPROVER' ? '/review' : '/upload');
    } catch (err) {
      this.encodedCredentials = null;
      this.currentUser.set(null);
      throw err;
    }
  }

  logout(): void {
    this.encodedCredentials = null;
    this.currentUser.set(null);
    this.router.navigateByUrl('/login');
  }
}
