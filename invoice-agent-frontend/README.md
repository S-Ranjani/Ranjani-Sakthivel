# Invoice Agent UI

Angular 19 frontend for the Invoice Agent backend (`../invoice-agent`). Two screens, gated by role: an **Upload** page and a **Review Queue**, both talking to the backend over HTTP Basic auth.

## What it does

- **Login** (`/login`) — no dedicated login endpoint exists on the backend, since it uses HTTP Basic auth. "Logging in" here means: encode the entered username/password, send it as an `Authorization` header on `GET /api/auth/me`, and only keep it if the backend accepts it. Credentials are held in memory only (an Angular `signal`, not `localStorage`) — refreshing the page logs you out.
- **Upload** (`/upload`, reachable by `UPLOADER` or `APPROVER`) — pick a file, submit it to `POST /api/invoices/process/multipart` with a freshly generated idempotency key, see the resulting `InvoiceResponse` (extraction confidence, category, violations, outcome).
- **Review Queue** (`/review`, `APPROVER` only) — lists everything in `PENDING_REVIEW` via `GET /api/invoices/reviews/pending`, lets you select one, view the original image with bounding boxes overlaid on top of the extracted fields, and submit an approve/reject decision via `POST /api/invoices/{id}/review`.

Route access is enforced client-side by `roleGuard(...)` in `app.routes.ts`, mirroring the backend's own role restrictions (`APPROVER`-only for the review endpoints) — the backend still enforces this independently, the guard is just for UX.

## Project structure

```
src/app/
  core/
    auth/            AuthService (login/logout, in-memory credentials), auth.guard.ts (role-based route protection),
                      auth.interceptor.ts (attaches the Basic auth header to every HTTP request)
    invoice/         InvoiceService — typed API client mirroring the backend's InvoiceResponse/Invoice/LineItem/
                      BoundingBox/RuleViolation shapes field-for-field
  features/
    login/           Username/password form
    upload/          File picker + submit + result display
    review/          ReviewQueueComponent (the list) + ReviewDetailComponent (single-invoice view,
                      correction form, bounding-box highlighting)
```

## Running it

Requires Node.js and the backend running at `http://localhost:8080` (see `../invoice-agent/README.md`).

```bash
npm install
npm start        # or: ng serve
```

Opens at `http://localhost:4200`. The backend's CORS config explicitly allows this origin.

Log in with one of the backend's demo accounts:

| Username | Password | Role | Lands on |
|---|---|---|---|
| `uploader` | `uploader123` | `UPLOADER` | `/upload` |
| `approver` | `approver123` | `APPROVER` | `/review` |

To point at a different backend, edit `src/environments/environment.ts`:

```ts
export const environment = {
  apiUrl: 'http://localhost:8080'
};
```

## Building

```bash
ng build
```

Output goes to `dist/`.

## Tests

```bash
ng test
```

Runs the Karma/Jasmine unit test suite.

## Known limitations

Session state is memory-only by design (no token persistence) — a page refresh always returns to `/login`, which is an intentional scope decision for this project, not a bug. There's no signup or account management screen, since the backend has no such capability either — accounts are fixed in the backend's own config.
