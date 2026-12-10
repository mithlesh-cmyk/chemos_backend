# ChemOS Backend: Technical Architecture

ChemOS is a Java 21, Spring Boot REST API for sales, purchasing, inventory, operational reference data, CSV-based financial data, and user/permission management. It is currently implemented as a single deployable Spring Boot application backed by PostgreSQL. The architecture below reflects the checked-in source and deployment configuration.

Security findings and prioritized hardening requirements are documented in [readme/SECURITY_HARDENING.md](readme/SECURITY_HARDENING.md).

## System Context

The backend exposes versioned HTTP APIs consumed by a separate frontend. JSON is the normal request/response format; CSV and multipart file upload are used by import/export endpoints. The application and its scheduled jobs share one relational database.

```mermaid
flowchart LR
  User[Business user] --> UI[Web frontend]
  UI -->|HTTPS/HTTP REST: JSON, CSV, multipart| API
  subgraph API[ChemOS Spring Boot application]
    Security[Spring Security and JWT filter]
    Controllers[REST controllers]
    Services[Domain and application services]
    Persistence[Spring Data JPA repositories]
    Jobs[Scheduled stock snapshot]
    Startup[Seeders and schema compatibility runner]
    Security --> Controllers
    Controllers --> Services
    Services --> Persistence
    Jobs --> Services
    Startup --> Persistence
  end
  Persistence --> ORM[Hibernate ORM]
  ORM --> DB[(PostgreSQL)]
```

The application is a modular monolith, not a collection of independently deployed services. Authentication, sales, purchases, inventory, reporting, and reference data run in the same JVM and share the same database connection pool and deployment lifecycle.

## Runtime Architecture

The main runtime path is:

```mermaid
sequenceDiagram
  participant Client as Frontend
  participant Filter as JWT filter / Spring Security
  participant Controller as REST controller
  participant Service as Application service
  participant Repo as Spring Data repository
  participant DB as PostgreSQL
  Client->>Filter: HTTP request + Bearer token
  Filter->>Filter: Validate full-stage JWT; load active user and effective permissions
  Filter->>Controller: Establish authenticated SecurityContext
  Controller->>Controller: Check endpoint permission (@PreAuthorize)
  Controller->>Service: Validate/dispatch use case
  Service->>Repo: Read or write within transaction
  Repo->>DB: Hibernate/JPA query
  DB-->>Repo: Rows / update result
  Repo-->>Service: Entities or projections
  Service-->>Controller: Result / mapped response
  Controller-->>Client: HTTP status and JSON / CSV
```

For a request without a full access token, security rejects protected routes with `401`. An authenticated user lacking the endpoint's permission receives `403`. Authentication and endpoint permissions are enforced on the backend; frontend permission data is only suitable for driving interface visibility.

## Application Structure

| Package | Responsibility |
| --- | --- |
| `chemos.chem_os.controller` | HTTP boundary for domain APIs: request parameters, payloads, status/response construction, file transfers, and permission annotations. |
| `chemos.chem_os.services` | Business use cases and transaction boundaries for sales, purchases, links, stock, reference data, CSV imports, audit events, and current-user context. |
| `chemos.chem_os.repository` | Spring Data JPA repositories and domain-specific queries/projections. |
| `chemos.chem_os.model` | JPA entities representing transactions, inventory, reference data, uploads, stock snapshots, and audit records. |
| `chemos.chem_os.dto` | Request/response records and transfer shapes used by API operations. |
| `chemos.chem_os.mapper` | Entity/DTO conversions for selected domains, including sales, purchases, company, product, port, and other reference data. |
| `chemos.chem_os.auth.controller` | Login, 2FA, user administration, role listing, and permission override endpoints under `/api/v1/auth`. |
| `chemos.chem_os.auth.service` | Password authentication, TOTP and backup-code workflows, permission resolution, and user/override management. |
| `chemos.chem_os.auth.security` | Stateless security configuration, JWT issue/validation, request authentication, TOTP-secret encryption, and login rate limiting. |
| `chemos.chem_os.auth.model` / `repository` | JPA entities and repositories for users, roles, permissions, per-user restrictions, TOTP credentials, and backup codes. |
| `chemos.chem_os.auth.config` | Permission/admin seeding and a startup compatibility migration for sale-purchase-link schema changes. |

The Spring Boot entry point is `ChemOsApplication`. It enables component scanning, auto-configuration, and scheduling. Controllers depend on services rather than accessing repositories directly; services coordinate persistence and cross-cutting operations such as audit logging.

## Business Domains and API Surface

The principal REST resource groups are:

| Domain | API base path | Main responsibilities |
| --- | --- | --- |
| Authentication and administration | `/api/v1/auth` | Password challenge, 2FA enrollment/verification/recovery, current-user permissions, user lifecycle, and roles. Permission overrides are under `/api/v1/auth/users/{username}/permission-overrides`. |
| Sales | `/api/v1/sales` | Create/read/update, confirm/cancel, lifted quantity, filtering, CSV import/export, and summaries. |
| Purchases | `/api/v1/purchase` | Purchase orders, confirmation/cancellation, receipt updates, physical-stock workflows, and export. |
| Sale-purchase links | `/api/v1/links` | Link sale and purchase quantities, list links by user or transaction, and track negative-link history. |
| Inventory and stock analytics | `/api/v1/stock-stats` plus purchase physical-stock routes | Vessel/product/port stock views, summaries, history, and daily incoming-unsold snapshots. |
| Reference data | `/api/v1/companies`, `/products`, `/ports`, `/countries`, `/payment-terms`, `/market-status`, `/transit-days`, `/salespersons` | Search, suggestions, and maintenance of business lookup data. |
| Financial uploads and audit | `/api/v1/cost-csv`, `/revenue-csv`, `/pl`, `/api/v1/audit` | Upload and query cost, revenue, and P&L rows; inspect audit events. |
| Vessel discharge port summaries | `/api/v1/vessel-dish-port-summary` | Read all rows from the existing `public.vessel_dish_port_summary_csv` table. |

### Vessel discharge port summary API

`GET /api/v1/vessel-dish-port-summary` requires a valid bearer access token and
returns `200 OK` with a JSON array of all rows, ordered by `id` ascending. There
is no pagination; an empty table returns `[]`. This is a read-only
API and does not import data or recreate the existing table.

Optionally pass `?product_id=PROD-1` to return only rows whose `"product id"`
exactly matches that metadata product ID. Omitting the parameter returns all
rows. A product with no matching summaries (including an unknown ID) returns
`200 OK` with `[]`. Blank IDs or IDs longer than 255 characters return `400`.
Filtered results are also ordered by `id` ascending and use the same response shape.

Each object includes `id`, `product`, `vessel_name`, `dish_port_clean`,
`total_qty`, `shipment_count`, `avg_waiting_days`, `avg_berth_days`,
`dish_port_share`, `ship_id`, `product_id`, `port_id`, and `created_at`.
Nullable database values remain JSON `null`. Decimal values are JSON numbers;
`created_at` is an ISO local date-time without a timezone.

The summary's `"product id"` and `"port id"` reference `public.products(id)` and
`public.ports(id)`. The model exposes lazy `productReference` and `portReference`
associations; the scalar ID fields remain the write mappings and the API response
is unchanged. These references are nullable, with no cascading writes or deletes.

For the existing database, run this query once after reviewing the data:

```sql
ALTER TABLE public.vessel_dish_port_summary_csv
    ADD CONSTRAINT fk_vessel_dish_port_summary_product
        FOREIGN KEY ("product id") REFERENCES public.products(id)
        ON DELETE NO ACTION ON UPDATE NO ACTION,
    ADD CONSTRAINT fk_vessel_dish_port_summary_port
        FOREIGN KEY ("port id") REFERENCES public.ports(id)
        ON DELETE NO ACTION ON UPDATE NO ACTION;
```

All non-null IDs must already exist in the metadata tables; orphan IDs cause the
query to fail rather than silently modify data. Referenced metadata cannot be
deleted or have its ID changed while summary rows still reference it.

The domain model uses `Sales` and `Purchase` as core transaction records, connected by `SalePurchaseLink`. Inventory-related records include physical and dump stock and `IncomingUnsoldSnapshot`. Supporting entities hold products, companies, ports, countries, payment terms, market status, and salespeople. CSV upload metadata and imported entries are persisted separately from the transactional records. JPA associations are used for several references (for example, product, port, status, and salesperson), while some legacy business values remain represented as strings; the model is therefore not uniformly normalized.

## Authentication and Authorization

The security configuration is stateless: CSRF, form login, and HTTP Basic are disabled; the JWT filter runs before the standard username/password filter. Login uses a two-stage flow:

1. `POST /api/v1/auth/login` verifies the password and returns a short-lived pre-auth challenge token, not a normal API access token.
2. The client either initializes and confirms TOTP enrollment or verifies a TOTP/backup code. Successful completion issues a full-stage signed JWT. TOTP secrets are encrypted for storage; backup codes are stored as hashes and consumed once.

For each full-token request, `JwtAuthFilter` validates the token, reloads the active user and role/permission data, resolves effective permission codes, and installs them as Spring Security authorities. A role's own permissions and its explicitly configured inheritance (`NONE`, `ALL`, or `SELECTED`) are combined with per-user `ALLOW` overrides; `DENY` overrides are applied last. A parent link alone grants nothing. A super role receives every defined permission. Controllers enforce these codes with `@PreAuthorize`. Some services additionally apply record-ownership scoping for roles marked as restricted; this is separate from endpoint-level permission checks.

Passwords use BCrypt. The JWT service signs tokens with HS256 and sets a 24-hour full-token lifetime. Login and 2FA failure/lockout behavior is implemented in the security/auth services. CORS is allow-listed in `SecurityConfig`; update that list when frontend origins change.

## Persistence and Background Work

Spring Data JPA and Hibernate provide ORM and repository access to PostgreSQL. Service methods use Spring transaction annotations for multi-step writes and read-only operations. Apache Commons CSV is used for CSV parsing; Jackson handles JSON and Java time serialization. Actuator exposes health and info endpoints for deployment checks.

The application enables scheduling. `VesselStockStatsService` runs a transactional job at 00:30 Asia/Kolkata each day to calculate and persist the previous day's incoming-unsold snapshot, then records an audit event. This job runs inside each application instance; the current deployment is configured as one service process per environment, so horizontal scaling would require a single-run/leader-election strategy to prevent duplicate scheduling.

On startup, `DataSeeder` idempotently seeds permission definitions, the super-admin role, and an initial admin user if absent. `SalePurchaseLinkSchemaMigration` checks and adds selected compatibility columns/table using `JdbcTemplate`. These startup actions are in addition to Hibernate schema handling.

## Configuration and Deployment

| Runtime | Port | Database/schema behavior | Configuration source |
| --- | ---: | --- | --- |
| Default | `8081` | `ddl-auto=update` | `application.properties` |
| Development | `8082` | `ddl-auto=update` | `application-dev.properties` with `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, JWT and TOTP keys from environment. |
| Production | `8083` | `ddl-auto=validate` | `application-prod.properties` with the same secrets and DB settings supplied from environment. |

### Purchase receipts deployment and API

Before deploying this feature, back up the database and run the Flyway migration in
`src/main/resources/db/migration/V1__purchase_receipts.sql` against the existing
PostgreSQL schema with all application writers stopped. Flyway is not bundled or
automatically run by this application; use a separately managed Flyway installation.
For an existing schema with no Flyway history, baseline it at version `0` and then
run `migrate` with this directory as its migration location. Check existing Flyway
history and resolve version conflicts before running it. The migration archives the
old `quantity_received` and `pay_due_date` values in `purchase_receipt_legacy_archive`,
then resets them: historical lots cannot be reconstructed without receipt numbers,
payment dates, and amounts. Reconcile archived records by entering the actual lots.

Confirmed purchases support `GET /api/v1/purchase/{purchaseId}/receipts`,
`POST /api/v1/purchase/{purchaseId}/receipts`, and
`PUT` or `DELETE /api/v1/purchase/receipts/{receiptId}`. GET returns `receipts`,
`payments` and `summary`; create/update return `receipt` and `summary`; DELETE returns HTTP 200
with the updated summary. GET requires `PURCHASE_VIEW`; writes require `PURCHASE_EDIT`.
Receipts are ordered by creation time, then ID. Receipt numbers are trimmed and
case-sensitive within a purchase. Quantity and amount must be positive and fit
decimal(18,3) and decimal(18,2), respectively.

Example POST or PUT body:

```json
{
  "quantity": 500.000,
  "receiptNo": "BL-2026-0042",
  "payDueDate": "2026-12-20",
  "paymentDate": "2026-12-15",
  "amountInr": 1050000.00
}
```

`quantityReceived` is maintained from receipt quantities; `payDueDate` is the earliest
due date among all receipts, including paid or past-due receipts, or null when there
are none. The legacy `PATCH /api/v1/purchase/{id}/receipt` now returns 409 and must
not be used to edit these derived fields. If the purchase has no ordered quantity,
the receipts API returns 409 rather than calculating an unreliable remaining quantity.
Over-receipt is allowed and reported in the summary.

#### Two ways to record a receipt

1. **Quantity entry** — `POST /receipts` with `quantity` and `receiptNo` (the B/L / receipt
   tracking number). `payDueDate` is optional. `paymentDate` and `amountInr` are optional but
   must be sent together; when sent, that amount counts as paid directly on the receipt.
2. **Payment entry** — one payment split across several of the purchase's existing B/L numbers:

   ```json
   {
     "paymentDate": "2026-12-15",
     "payDueDate": "2026-12-20",
     "amountInr": 100000.00,
     "allocations": [
       { "receiptId": "receipt-uuid-1", "amountInr": 60000.00 },
       { "receiptId": "receipt-uuid-2", "amountInr": 40000.00 }
     ]
   }
   ```

   `POST /api/v1/purchase/{purchaseId}/payments` (201 `{payment, summary}`),
   `PUT /api/v1/purchase/payments/{paymentId}` (200 `{payment, summary}`; allocations are
   replaced by the list sent) and `DELETE /api/v1/purchase/payments/{paymentId}` (200 summary).
   Writes need `PURCHASE_EDIT`. The allocations must be non-empty, each receipt must belong to
   the purchase and appear once, and they must add up to `amountInr` (otherwise 400). A receipt
   that has payment allocations cannot be deleted (409) until those payments are changed.

The final linkage is `GET /receipts`: it returns `receipts` (each with `amountInr` paid
directly, `allocatedAmountInr` from payments, and `paidAmountInr`, the sum of both),
`payments` (with their allocations) and `summary`, where `totalAmountInr` is the total paid.
The purchase's `payDueDate` is the earliest due date across receipts and payments.
Run `V2__purchase_payments.sql` after `V1__purchase_receipts.sql`; it makes receipt payment
fields optional and adds the `purchase_payment` and `purchase_payment_allocation` tables.

Local `docker-compose.yml` starts PostgreSQL 17 only; it does not containerize the API. Ensure the active Spring profile and database URL target that local database when using Compose. Production schema changes are not automatically created by Hibernate: `sql/2fa_schema.sql` documents the 2FA tables that must exist for production validation. There is no Flyway or Liquibase dependency in the Maven manifest, so schema evolution currently relies on Hibernate in update-mode environments, explicit SQL, and the targeted startup compatibility runner.

The GitHub Actions workflows build a Java 21 Maven JAR on pushes to `development` and `main`, copy the JAR/configuration to EC2 over SSH, invoke the environment's deployment script, and check `/actuator/health`. The workflows currently use `mvn clean package -DskipTests`; they do not gate deployment on the test suite. Development and production use separate service directories/profiles and ports, with systemd unit files checked in under `scripts/`.

**Configuration security:** the checked-in default `application.properties` currently contains hard-coded database and cryptographic configuration. Treat those values as exposed, rotate them if they are real, and move secrets to environment variables or a secret manager. Do not copy secrets into this documentation. The development/production profiles and deployment workflows already use environment variables for these settings.

## Build and Tests

Requirements: Java 21 and Maven (or the included Maven wrapper). Build with `./mvnw clean package` on Unix-like shells or `mvnw.cmd clean package` on Windows. Tests are under `src/test/java`; current focused coverage includes authentication, 2FA, TOTP-secret encryption, and login rate limiting, plus the Spring application context test. Run the full suite with `./mvnw test` or `mvnw.cmd test` before release; the deployment workflows currently skip it.

## Architecture Notes and Constraints

- The backend is a single-process modular monolith with a shared PostgreSQL schema; there are no separately deployed domain services or frontend assets in this repository.
- Authorization is permission-code based and refreshed from the database during JWT authentication, rather than trusting a role claim as the complete permission set.
- Database migration ownership is split across Hibernate, startup JDBC compatibility logic, and manually applied SQL. Production releases that add/change schema must coordinate those steps before application rollout.
- Scheduled snapshot work has no distributed lock in the application code. Keep one active instance per environment until scheduling is made cluster-safe.
- The current CI deployment workflows build but skip tests. Treat the local Maven test command as a required release check until the pipeline is updated.

---

# ChemOS Auth + 2FA — Frontend Integration Guide

This document covers everything needed to integrate the login/2FA flow,
user management (create/list/edit/get/deactivate), and role-driven UI
visibility (including restricting the dashboard to admins). All endpoints
live under `AuthController`
(`src/main/java/chemos/chem_os/auth/controller/AuthController.java`), base
path `/api/v1/auth`.

## Base URLs



CORS allows the exact HTTPS frontend origins `https://sumairo-os.org.in`
and `https://dev.sumairo-os.org.in`, plus the existing local/IP development
origins listed in [SecurityConfig.java](src/main/java/chemos/chem_os/auth/security/SecurityConfig.java).
If the frontend changes origin (scheme, hostname, or port), update that
allow-list and redeploy the backend before browser requests will succeed.
Do not use a wildcard origin with credentialed requests.

## The big picture: login is two steps, always

There is no single "login" call that returns a usable token. Every login
goes through **two requests**:

1. **`POST /login`** — username + password only. Never returns an access
   token. It returns a short-lived `preAuthToken` and tells you whether the
   user needs to **enroll** in 2FA (first time) or **verify** an existing
   2FA code.
2. Depending on the `status` from step 1, either:
   - **`POST /2fa/enroll/init`** → **`POST /2fa/enroll/confirm`** (first-time
     setup), or
   - **`POST /2fa/login/verify`** (already enrolled)

   Both of these use the `preAuthToken` as a Bearer token and, on success,
   return the **real** access token (`token` field) you use for every other
   API call.

```
POST /login (username, password)
        │
        ▼
  status = "ENROLLMENT_REQUIRED"          status = "VERIFICATION_REQUIRED"
        │                                          │
        ▼                                          ▼
POST /2fa/enroll/init (Bearer preAuthToken)  POST /2fa/login/verify
        │                                     (Bearer preAuthToken, code)
        ▼                                          │
POST /2fa/enroll/confirm                           │
 (Bearer preAuthToken, code)                       │
        │                                          │
        ▼                                          ▼
   real access token  ◄─────────────────────────────
        │
        ▼
  store token, use as
  "Authorization: Bearer <token>"
  on every subsequent request
```

**Important:** the `preAuthToken` only works on the `/2fa/**` endpoints. It
carries no permissions — do not store it as if it were a session token, and
do not send it as the `Authorization` header for any other API call.

---

## Step 1 — `POST /login`

**Request**
```json
{
  "username": "jdoe",
  "password": "correct-horse-battery-staple"
}
```

**Response `200 OK`**
```json
{
  "status": "ENROLLMENT_REQUIRED",
  "preAuthToken": "eyJhbGciOi...",
  "username": "jdoe"
}
```
`status` is one of:
- `"ENROLLMENT_REQUIRED"` — this user has no 2FA set up yet → go to
  **Step 2A**.
- `"VERIFICATION_REQUIRED"` — this user already has 2FA enabled → go to
  **Step 2B**.

**Errors**
- `401 Unauthorized` — wrong username/password, or account disabled.
- `429 Too Many Requests` — too many failed attempts for this username
  (5 failures locks it out for 15 minutes). Show the message to the user
  and don't let them retry immediately.

---

## Step 2A — First-time setup (`ENROLLMENT_REQUIRED`)

### `POST /2fa/enroll/init`
Header: `Authorization: Bearer <preAuthToken>`
No request body.

**Response `200 OK`**
```json
{
  "secretBase32": "JBSWY3DPEHPK3PXP",
  "otpauthUri": "otpauth://totp/ChemOS:jdoe?secret=JBSWY3DPEHPK3PXP&issuer=ChemOS&algorithm=SHA1&digits=6&period=30"
}
```
Render `otpauthUri` as a QR code (e.g. with `qrcode.react` or any
`otpauth://` QR library) for the user to scan with Google
Authenticator / Authy / 1Password, etc. Also show `secretBase32` as
selectable text as a manual-entry fallback for users who can't scan a QR
code.

**Errors**
- `409 Conflict` — this user already has 2FA enabled (shouldn't happen if
  you only call this after `ENROLLMENT_REQUIRED`).

### `POST /2fa/enroll/confirm`
Header: `Authorization: Bearer <preAuthToken>`

**Request** — the 6-digit code currently shown in the user's authenticator
app, to prove they scanned the QR code correctly:
```json
{ "code": "123456" }
```

**Response `200 OK`**
```json
{
  "token": "eyJhbGciOi...",
  "username": "jdoe",
  "role": "SALES_MANAGER",
  "backupCodes": [
    "AB12-CD34", "EF56-GH78", "IJ90-KL12", "MN34-OP56", "QR78-ST90",
    "UV12-WX34", "YZ56-AB78", "CD90-EF12", "GH34-IJ56", "KL78-MN90"
  ]
}
```

**This is the only time `backupCodes` is ever returned.** Show them once,
in a screen the user can screenshot/print/copy (e.g. "Save these — you
won't see them again"), and make them explicitly acknowledge before
continuing. These are one-time recovery codes for when the user loses
their authenticator device — each one works exactly once, in place of a
6-digit code, at the `/2fa/login/verify` step.

`token` is the real access token — store it and proceed as logged in
(see **After login**, below).

**Errors**
- `400 Bad Request` — enrollment was never initiated (call `/enroll/init`
  first).
- `401 Unauthorized` — wrong code.
- `409 Conflict` — already enrolled.
- `429 Too Many Requests` — 5 wrong codes locks the account for 15 minutes.

---

## Step 2B — Returning user (`VERIFICATION_REQUIRED`)

### `POST /2fa/login/verify`
Header: `Authorization: Bearer <preAuthToken>`

**Request** — either a 6-digit authenticator code, or one of the user's
remaining backup codes (case-insensitive):
```json
{ "code": "123456" }
```
or
```json
{ "code": "ab12-cd34" }
```

**Response `200 OK`**
```json
{
  "token": "eyJhbGciOi...",
  "username": "jdoe",
  "role": "SALES_MANAGER"
}
```
Store `token` — this is the real access token.

**Errors**
- `400 Bad Request` — this user isn't enrolled in 2FA at all (shouldn't
  happen if you followed `status` from Step 1 correctly).
- `401 Unauthorized` — wrong code, or (if a 6-digit code) the *same* code
  was already used in the last 90 seconds — tell the user to wait for
  their app to generate a new code.
- `429 Too Many Requests` — 5 wrong codes locks the account for 15 minutes.
  If the user is out of options, they need an admin to unlock or reset
  their 2FA (see below).

Each backup code works once. Consider showing a warning in your UI once a
user is down to their last couple of backup codes — you can check this
via the admin status endpoint below, or just track "this was the last one
that worked" client-side if you ever expose that count in your own UI.

---

## After login — using the access token

Every other API call (everything not under `/auth/login` or `/auth/2fa/**`)
requires:
```
Authorization: Bearer <token>
```
The token is valid for 24 hours. There is currently no refresh-token flow —
when it expires, calls will start returning `401 Unauthorized` and the user
needs to log in again from Step 1.

### `GET /me`
Header: `Authorization: Bearer <token>`

Call this right after login to get the user's permissions and drive your
UI (which nav items/buttons/routes to show). **This is a UX convenience,
not your security boundary** — the backend enforces permissions
server-side on every endpoint regardless of what this returns, so don't
skip real error handling on `403` responses just because you checked this.

**Response `200 OK`**
```json
{
  "user": {
    "username": "jdoe",
    "name": "Jane Doe",
    "role": "SALES_MANAGER",
    "roleDisplayName": "Sales Manager"
  },
  "permissions": ["SALE_VIEW", "SALE_CREATE", "PURCHASE_VIEW", "..."],
  "modules": {
    "sales":     { "canView": true, "canCreate": true, "canEdit": false, "canApprove": false },
    "purchases": { "canView": true, "canCreate": false, "canEdit": false, "canApprove": false },
    "company":   { "canView": true, "canCreate": false, "canEdit": false, "canApprove": false },
    "products":  { "canView": true, "canCreate": false, "canEdit": false, "canApprove": false },
    "dashboardVisible": false
  }
}
```

`modules.dashboardVisible` is `true` only for users whose role carries the
`DASHBOARD_VIEW` permission — by default that's just `ADMIN` (it's a
super-role, so it always gets every permission). No other role has it
unless an admin explicitly grants it via role management. **Use this flag
to hide the dashboard nav item/route for everyone else.** As with every
other flag on this endpoint, it's a UX convenience — if a dashboard *data*
endpoint gets added on the backend later, it will enforce this
server-side too, so don't rely on hiding the link alone.

---

## User management (admin/manager screens)

All endpoints below require the caller's token to carry the
`USER_MANAGEMENT` permission (typically `ADMIN`, but any role that's been
granted it — e.g. a "manager" role — can use these too). No request body
ever returns a password — passwords are one-way hashed and are never
retrievable, by design.

### `POST /users` — create a user
```json
// Request
{
  "username": "jdoe",
  "password": "temporary-password-123",
  "roleId": "sales_manager",
  "name": "Jane Doe",
  "email": "jane@example.com"
}
```
```json
// Response 200 OK
{
  "id": "3f2e9b1a-...-uuid",
  "username": "jdoe",
  "isActive": true,
  "name": "Jane Doe",
  "email": "jane@example.com",
  "role": "SALES_MANAGER",
  "roleDisplay": "Sales Manager",
  "permissions": ["SALE_VIEW", "SALE_CREATE", "..."]
}
```
The password you send here is the one and only time it exists in plain
text on the wire — show it to the admin/manager in their own UI if you
want them to note it down (e.g. right after this call succeeds), but it
is never returned again by any endpoint afterward.

### `GET /users` — list all users
Returns an array of the same `UserResponse` shape as above (no password
field — it's never included). Use this to render your users table,
including the `name`/`email` columns.

### `GET /users/{id}` — get one user's details
Path param is the user's `id` (UUID, from the list response). Returns the
same `UserResponse` shape. Use this to populate an edit-user form.

### `PATCH /users/{username}` — edit a user's details
Path param here is `username` (not `id`).
```json
// Request — newPassword is optional
{
  "roleId": "sales_manager",
  "name": "Jane A. Doe",
  "email": "jane.doe@example.com",
  "newPassword": "only-send-this-if-resetting-it"
}
```
Returns the updated `UserResponse`. Omit `newPassword` (or send `null`)
to leave the existing password untouched — this is how a manager "resets"
a user's password without ever being able to see the current one: she
types a brand-new one here, which becomes the user's password going
forward. If you send it, it must be at least 6 characters (`400 Bad
Request` otherwise).

### `PATCH /users/{username}/toggle` — activate/deactivate a user
No body. Flips `isActive`. A deactivated user can't log in
(`401 Unauthorized` at `/login`). Returns the updated `UserResponse`.

### `GET /roles` — list roles (for populating a role dropdown)
```json
[
  {
    "id": "sales_manager",
    "name": "SALES_MANAGER",
    "displayName": "Sales Manager",
    "isSuperRole": false,
    "parentRoleId": null,
    "permissions": ["SALE_VIEW", "SALE_CREATE", "SALE_EDIT"],
    "inheritanceMode": "NONE",
    "selectedInheritedPermissions": [],
    "inheritedPermissions": [],
    "effectivePermissions": ["SALE_CREATE", "SALE_EDIT", "SALE_VIEW"]
  }
]
```
Use `id` as the `roleId` value when creating/editing a user.

## Permission administration (backend contract)

All permission administration endpoints below require `ROLE_MANAGEMENT`, not a
business permission such as `PURCHASE_EDIT`. This is a trusted administrative
capability: its holders can grant any defined permission, including administrative
permissions, even if they do not personally hold the permission being granted.
Do not grant it to ordinary executives or managers unless that authority is intended.
`GET /api/v1/auth/roles` and `GET /api/v1/auth/users` accept either
`USER_MANAGEMENT` or `ROLE_MANAGEMENT`; user creation and role assignment still
require `USER_MANAGEMENT`.

### Deployment prerequisite (manual, not executed automatically)

The role mapping now needs an `inheritance_mode` column and a
`role_inherited_permissions` join table. The PostgreSQL script
[`sql/permission_inheritance_schema.sql`](sql/permission_inheritance_schema.sql)
is a **manual deployment prerequisite**, not a startup migration. Review, back up,
and apply it only with approval before deploying this backend. Do not start this
version against an unprepared production schema.

The script defaults **existing and new roles to `NONE`**, preserving their direct
grants and user overrides but disabling previously automatic parent grants.
Parent links are retained. Review affected roles before rollout. Hibernate's
existing `ddl-auto` configuration can also modify a database when the application
starts; use `validate` for a controlled production deployment after migration.
No production database is required for the permission tests.

Manager-role seed defaults apply only to newly created roles. Restarting no
longer restores permissions removed from an existing role by an administrator.

### Endpoints

All paths below start with `/api/v1/auth` and require the caller's full access token.

| Method | Path | Purpose |
|---|---|---|
| GET | `/permissions` | All permission definitions: `id`, `permissionCode`, `displayName`, `module`; use `module` to group UI columns |
| GET | `/roles` | Roles with direct, selected, inherited, and effective permission codes |
| GET | `/roles/{roleId}/permissions` | One role's permission configuration (same shape as a `/roles` item) |
| PUT | `/roles/{roleId}/permissions` | Replace the entire role permission configuration |
| GET | `/users` | User list for selecting whose overrides to administer |
| GET | `/users/{username}/permissions` | `{username, role, overrides, effectivePermissions}`; `role` is the full role configuration |
| GET | `/users/{username}/permission-overrides` | All explicit user overrides |
| PUT | `/users/{username}/permission-overrides/{permissionCode}` | Set or replace one `ALLOW` or `DENY` override |
| DELETE | `/users/{username}/permission-overrides/{permissionCode}` | Remove one override, returning that permission to the role default (`204`) |

### Response and request examples

`GET /permissions` returns permission definitions. Use `permissionCode` in all
write requests; `id` is the database permission ID and is not accepted in place
of the code.

```json
[
  {
    "id": "pur_edit",
    "permissionCode": "PURCHASE_EDIT",
    "displayName": "Edit Purchases",
    "module": "PURCHASES"
  }
]
```

`GET /roles/{roleId}/permissions` and the corresponding item in `GET /roles`
return:

```json
{
  "id": "pur_exe",
  "name": "PURCHASE_EXECUTIVE",
  "displayName": "Purchase Executive",
  "isSuperRole": false,
  "parentRoleId": "pur_man",
  "permissions": ["PURCHASE_CREATE", "PURCHASE_VIEW"],
  "inheritanceMode": "SELECTED",
  "selectedInheritedPermissions": ["PURCHASE_APPROVE"],
  "inheritedPermissions": ["PURCHASE_APPROVE"],
  "effectivePermissions": [
    "PURCHASE_APPROVE",
    "PURCHASE_CREATE",
    "PURCHASE_VIEW"
  ]
}
```

The role update endpoint accepts and returns this role shape (the request does
not include the read-only `id`, `name`, `displayName`, `isSuperRole`,
`inheritedPermissions`, or `effectivePermissions` fields):

```http
PUT /api/v1/auth/roles/pur_exe/permissions
Content-Type: application/json

{
  "parentRoleId": "pur_man",
  "inheritanceMode": "SELECTED",
  "permissions": ["PURCHASE_CREATE", "PURCHASE_VIEW"],
  "selectedInheritedPermissions": ["PURCHASE_APPROVE"]
}
```

`GET /users/{username}/permissions` returns the user's role configuration,
explicit overrides, and final permissions:

```json
{
  "username": "daisy10",
  "role": {
    "id": "pur_exe",
    "name": "PURCHASE_EXECUTIVE",
    "displayName": "Purchase Executive",
    "isSuperRole": false,
    "parentRoleId": "pur_man",
    "permissions": ["PURCHASE_CREATE", "PURCHASE_VIEW"],
    "inheritanceMode": "NONE",
    "selectedInheritedPermissions": [],
    "inheritedPermissions": [],
    "effectivePermissions": ["PURCHASE_CREATE", "PURCHASE_VIEW"]
  },
  "overrides": [
    {
      "username": "daisy10",
      "permissionCode": "PURCHASE_EDIT",
      "displayName": "Edit Purchases",
      "effect": "DENY",
      "reason": "Can create orders but not edit them"
    }
  ],
  "effectivePermissions": ["PURCHASE_CREATE", "PURCHASE_VIEW"]
}
```

Set or replace a user override with `{"effect":"ALLOW"}` or
`{"effect":"DENY","reason":"..."}`. The response has the same shape as an
item in `overrides`. To return a permission to the role default, call DELETE;
it returns `204 No Content`. `GET /users/{username}/permission-overrides`
returns just the overrides array.

### Suggested frontend behavior

- Show permission administration only when the current user's `/me` response
  includes `ROLE_MANAGEMENT`.
- In the role editor, group the `GET /permissions` results by `module`. Allow
  direct grants to be selected independently of inheritance. `NONE` needs no
  parent; `ALL` and `SELECTED` need a non-super parent. For `SELECTED`, show
  only that parent's direct `permissions` as selectable inherited rights.
- Treat `inheritedPermissions` and `effectivePermissions` as read-only previews.
  After saving a role, use the returned role response to refresh the view.
- In the user editor, list all permissions and show three states: role default,
  `ALLOW`, or `DENY`. Determine role default from `role.effectivePermissions`,
  and the final state from the user's `effectivePermissions`. Use PUT for
  `ALLOW`/`DENY` and DELETE for role default, then reload the user's permission
  response.
- Render super-role users read-only for per-user overrides; the backend rejects
  override changes for those users with `400`.
- A `403` means the caller lacks the required administrative permission. A
  `404` can mean a missing role, user, or permission, or a DELETE for an
  override that does not exist. Display API failures rather than silently
  treating them as successful saves.

Role update example:

```json
{
  "parentRoleId": "pur_man",
  "inheritanceMode": "SELECTED",
  "permissions": ["PURCHASE_CREATE"],
  "selectedInheritedPermissions": ["PURCHASE_VIEW"]
}
```

This example grants the role `PURCHASE_CREATE` directly and inherits only
`PURCHASE_VIEW`. It does not inherit `PURCHASE_EDIT` or `PURCHASE_APPROVE`.
Responses use the expanded role shape shown above. All permission arrays use
**permission codes**, not database permission IDs; `parentRoleId` uses a role ID.

- `NONE`: only direct `permissions` apply, irrespective of a parent link.
- `ALL`: adds every **direct** permission of the non-super parent.
- `SELECTED`: adds only selected codes that the parent currently holds directly.
  Removing a grant from the parent removes its inherited effect on the next
  request. The selection is retained, so restoring the parent grant restores the
  inherited effect. Direct child grants and user `ALLOW` overrides remain independent.
- Inheritance is exactly one level; grandparents and super-role parents never
  contribute permissions.
- A PUT replaces, rather than appends to, the role configuration. All three
  fields `inheritanceMode`, `permissions`, and `selectedInheritedPermissions` are
  required. Use empty arrays intentionally to clear permissions. Send
  `parentRoleId: null` to remove a parent link.
- `selectedInheritedPermissions` must be empty for `NONE` or `ALL`.
  `ALL` and `SELECTED` require a non-super parent. Unknown codes, selections
  outside the parent's direct grants, hierarchy cycles, and super-role edits
  return `400`. Missing roles return `404`.

User override example:

```http
PUT /api/v1/auth/users/daisy10/permission-overrides/PURCHASE_EDIT
Content-Type: application/json

{"effect":"DENY","reason":"May create orders but must not edit existing orders"}
```

User permission precedence is:

```text
(direct role grants + configured inheritance + user ALLOW) - user DENY
```

Each user therefore has three UI states per right: **role default**, **ALLOW**,
or **DENY**. To restore role default, DELETE the override (there is no `INHERIT`
override effect). ALLOW can grant a permission beyond the user's role; DENY can
remove direct or inherited rights. Changing one user does not modify their role
or other users. Role changes do not erase existing user overrides, so review them
when reassigning a user. Super-role users always have every permission; attempts
to set/remove overrides for them return `400`. A missing user, unknown permission
code, or deleting a nonexistent override returns `404`. Changes are audit logged.

The same APIs work for sales, purchases, and other permission modules; no role
name is hardcoded into permission resolution. Without `PURCHASE_EDIT`, both
confirmed and unconfirmed purchase edits are denied. `PURCHASE_APPROVE` remains
separate. The equivalent rules apply to `SALE_EDIT` and `SALE_APPROVE`.
No right implicitly grants another: select `VIEW` separately where needed.

Backend authorities refresh on each authenticated request, so changes take
effect without issuing another JWT. Refresh `/api/v1/auth/me` in the frontend
to update buttons, module flags and navigation; frontend visibility is not the
security boundary. Previously any business-permission holder could manage that
permission's user overrides; these endpoints now require `ROLE_MANAGEMENT`.

---

## Admin: managing a user's 2FA

These require the caller's own token to carry the `USER_MANAGEMENT`
permission (i.e. an admin is logged in and calling these, not the affected
user). Use them to build an admin screen for "user is locked out / lost
their phone."

All three take `Authorization: Bearer <token>` (a normal, full-permission
token) and a `username` path variable, no body:

| Method | Path | What it does |
|---|---|---|
| `GET` | `/users/{username}/2fa/status` | Check enrollment + lockout state |
| `PATCH` | `/users/{username}/2fa/unlock` | Clear a failed-attempt lockout, keep 2FA enrolled |
| `PATCH` | `/users/{username}/2fa/reset` | Wipe 2FA entirely — user re-enrolls (new QR code) on next login |

All three return the same shape:
```json
{
  "username": "jdoe",
  "totpEnabled": true,
  "backupCodesRemaining": 6
}
```
Use `reset` when a user has lost their authenticator device entirely (no
backup codes left either). Use `unlock` when they just fat-fingered the
code too many times and are temporarily locked out but still have their
device.

---

## Error response shape

Errors come back as a JSON body with the HTTP status code as the source of
truth. **Branch your error handling on the HTTP status code, not on
parsing message text** — treat any `message`/`error` field in the body as
a nice-to-have for displaying to the user, not something to pattern-match
on in code. Status codes you'll see from this API:

| Status | Meaning here |
|---|---|
| `401` | Bad credentials / bad code / expired or missing token |
| `403` | Valid token, but missing the permission required for this action |
| `404` | Resource not found (e.g. unknown username on an admin endpoint) |
| `409` | Conflict (e.g. trying to enroll 2FA twice) |
| `429` | Rate-limited / locked out — read the message, back off, don't retry immediately |

> Note for the backend team: confirm whether `server.error.include-message`
> needs to be set to `always` — several of these errors carry specific,
> user-facing reason text (e.g. "Account locked... try again in 12
> minutes") that's only useful to the frontend if it actually reaches the
> response body.

---

## Minimal example (fetch)

```js
async function login(username, password) {
  const res = await fetch(`${BASE_URL}/api/v1/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  });
  if (!res.ok) throw await res.json().catch(() => ({ status: res.status }));
  return res.json(); // { status, preAuthToken, username }
}

async function verify2fa(preAuthToken, code) {
  const res = await fetch(`${BASE_URL}/api/v1/auth/2fa/login/verify`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${preAuthToken}`,
    },
    body: JSON.stringify({ code }),
  });
  if (!res.ok) throw await res.json().catch(() => ({ status: res.status }));
  return res.json(); // { token, username, role }
}

// After getting `token` back, store it and attach it to every future call:
async function authedFetch(path, options = {}) {
  return fetch(`${BASE_URL}${path}`, {
    ...options,
    headers: {
      ...options.headers,
      Authorization: `Bearer ${token}`,
    },
  });
}
```

## Where to store the token

Store `token` (and never `preAuthToken`, beyond the moment you use it) in
memory or `sessionStorage`/`localStorage` per your app's existing session
strategy — this backend doesn't set any cookies itself, so token storage
and attachment is entirely the frontend's responsibility.
