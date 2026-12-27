# System Design

## Nail Salon Management System

**Document status:** As-built design  
**Audience:** Product owners, developers, and system operators

> This document describes the current implementation. The original Vietnamese PDF was unavailable in the workspace, so this is an English design document based on the application source, database migrations, and configuration—not a verbatim translation of that PDF.

## 1. Purpose and scope

The system supports day-to-day operations for a nail salon: appointment scheduling, staff coordination, customer records, checkout, time tracking, and branch-specific data management. It is delivered as one web application with a responsive browser interface and a Java backend.

The interface is available in Vietnamese and English. Branch names remain in English in either locale.

### Goals

- Coordinate appointments, walk-ins, availability, and the service queue.
- Maintain customer, staff, service, invoice, gift-card, and time-clock records.
- Restrict staff access by role and assigned branch.
- Allow Admin users to switch branches and assign each branch a distinct shared color.
- Provide local development with H2 and production database support with PostgreSQL.

### Out of scope in the current implementation

- Customer accounts, OTP login, self-service appointment history, or customer rescheduling and cancellation.
- Online card processing or wallet payments.
- Sending SMS, email, voice calls, or marketing campaigns through an external provider.
- A hosted LLM-powered, always-on receptionist.
- Legally compliant payroll calculation.

## 2. System context

The application serves the staff interface and public booking/check-in actions from the same Spring Boot deployment. The browser requests static assets and communicates with REST endpoints using JSON. Live operational changes are announced through Server-Sent Events (SSE).

```mermaid
flowchart LR
    Staff["Admin, reception, and technician browsers"]
    Public["Public booking and check-in users"]
    App["Nail Studio web application<br/>Spring Boot + static UI"]
    DB[("H2 local / PostgreSQL production")]
    Photos[("Service photo storage")]

    Staff -->|"HTTPS, UI, REST, SSE"| App
    Public -->|"HTTPS, public UI and REST"| App
    App -->|"JPA / Hibernate + Flyway"| DB
    App -->|"Validated image files"| Photos
```

Payment gateways, messaging providers, and external AI services are not connected. The application does not send data to these providers in the current configuration.

## 3. Architecture

The system is a single deployable Spring Boot application organized into presentation, API/security, domain, persistence, and file-storage responsibilities.

```mermaid
flowchart TB
    Browser["Browser<br/>HTML, CSS, JavaScript"]
    Static["Static UI resources<br/>i18n, branch selector, views"]
    Security["Spring Security<br/>session, CSRF, role checks"]
    BranchScope["Branch scope filter<br/>resolve and validate branch"]
    API["REST controllers<br/>appointments, POS, CRM, staff, etc."]
    Domain["Domain models and business rules"]
    Repos["Spring Data JPA repositories"]
    DB[("H2 or PostgreSQL")]
    Storage[("Local/persistent photo directory")]
    Events["SSE event publisher"]

    Browser --> Static
    Browser -->|"JSON requests"| Security
    Security --> BranchScope
    BranchScope --> API
    API --> Domain
    Domain --> Repos
    Repos --> DB
    API --> Storage
    API --> Events
    Events -->|"Update notifications"| Browser
```

### Application layers

| Layer | Responsibility |
| --- | --- |
| Browser UI | Responsive salon workspace, language selection, forms, tables, branch selection, and public booking/check-in actions. |
| Security and request filters | Authenticate users, enforce CSRF protection and role permissions, and establish branch data scope for API requests. |
| REST controllers | Expose application and public endpoints for salon workflows. |
| Domain and persistence | Represent salon data and access it through Hibernate and Spring Data JPA repositories. |
| Database migrations | Evolve the schema through Flyway; Hibernate validates the resulting schema at startup. |
| File storage | Store validated service photos outside the relational database; metadata remains in the database. |
| Event publisher | Send update notifications to connected, authenticated clients over SSE. |

## 4. Technology stack

| Area | Technology |
| --- | --- |
| Language and runtime | Java 17+ |
| Application framework | Spring Boot 3.5 |
| HTTP and API | Spring MVC, JSON REST endpoints |
| Authentication and authorization | Spring Security, cookie-based sessions, CSRF tokens, role-based access control |
| Persistence | Spring Data JPA and Hibernate |
| Schema management | Flyway |
| Local database | H2 file database |
| Production database | PostgreSQL |
| User interface | Static HTML, CSS, and JavaScript |
| Live updates | Server-Sent Events |
| QR generation | ZXing |

## 5. Functional components

### Authentication and user roles

User accounts have an email, password hash, role, tenant, enabled state, and optional staff/customer association. Passwords are encoded with BCrypt. The roles used by the application are:

- **ADMIN** — organization-level administration, including switching branches and changing branch colors.
- **RECEPTIONIST** — front-desk operations such as appointments, customer records, queue handling, and checkout.
- **TECHNICIAN** — technician-facing schedule and time-clock functions within the assigned branch.

The login endpoint creates a server-side session. The security configuration allows one concurrent session per account. Failed logins are counted and can temporarily lock an account after repeated failures.

### Appointments and service queue

Appointments store customer, service, and staff identifiers, start/end times, status, source, check-in time, and optional group details. Availability checks and staff shifts are used to prevent scheduling outside declared availability or overlapping bookings.

The service queue and dashboard can refresh after SSE update notifications. The event stream carries update categories; protected API calls retrieve the branch-scoped records.

### Checkout and payments

Invoices capture subtotal, tax, discount, tip, total, status, customer, and payment method. Invoice lines support multiple services or appointments; payment records support split tender; tip allocations record staff shares. Foreign keys and unique constraints protect invoice children and appointment checkout from duplicate line creation.

Cash and gift cards are supported. Card, Apple Pay, and Google Pay processing is not integrated and is rejected rather than recorded as a successful payment.

### CRM and service photos

Customer records include contact information, loyalty points, preferences, visit details, and notes such as allergies. Service photo metadata is linked to customers and may also reference an appointment and staff member.

Uploads are restricted to PNG/JPEG image content, limited to 5 MB and 24 million pixels, validated, and normalized before storage. Photo files are stored in the configured file directory; the database stores their metadata and storage key.

### Staff, shifts, and time clock

Staff profiles include skills, role, commission, and time-clock data. Administrators can define day-specific shifts. Staff can clock in/out with a PIN; Admin users can issue single-use QR codes that expire after two minutes.

Payroll reports summarize recorded hours, paid service revenue, tips, and commissions. CSV export and printable receipts are available.

### Gift cards, marketing, and receptionist assistant

Gift cards have a tenant-scoped code and balance. The system supports issuance and balance redemption.

Marketing supports customer segments and draft/scheduled campaign records. The current application does not deliver campaigns.

The receptionist assistant supports basic local FAQ handling, structured appointment requests, conversation records, and receptionist handoff. It is a demo workflow, not an externally hosted AI or 24/7 messaging service.

## 6. Data model

The relational schema is managed by Flyway. Most business entities have a `tenant_id` column. The main tables are:

| Table | Purpose |
| --- | --- |
| `user_accounts` | Organization-level login accounts, roles, and account state. |
| `branches` | Branch identity, organization tenant, data tenant, name, city, active/primary state, and color. |
| `customers` | Customer contact details, preferences, notes, and loyalty points. |
| `staff_members` | Staff profile, skills, PIN hash, commission, and activity state. |
| `services` | Service catalog, category, duration, price, and commission rate. |
| `appointments` | Booking, staff/service/customer identifiers, schedule, source, and status. |
| `invoices` | Checkout totals and payment state. |
| `invoice_lines`, `invoice_payments`, `tip_allocations` | Invoice detail, split-tender records, and staff tip shares. |
| `staff_shifts`, `time_entries`, `time_clock_qr_tokens` | Staff availability and time-clock records. |
| `gift_cards` | Gift card code, balance, and active state. |
| `service_photos` | Photo metadata and storage references. |
| `marketing_campaigns` | Campaign segment, message template, channel, and schedule/status. |
| `ai_conversations` | Receptionist conversation, intent, and handoff metadata. |

Important integrity rules include tenant-scoped uniqueness for customer phone numbers, gift-card codes, and account emails; unique branch codes and data-tenant identifiers; and unique branch colors within an organization tenant. Invoice detail records, shifts, photos, and QR tokens use relational constraints where defined by the migrations.

## 7. Branch isolation and authorization

An organization tenant can contain multiple branches. The `branches.tenant_id` identifies the owning organization, while `branches.data_tenant_id` identifies the data scope for that branch. Business records use the selected branch's data-tenant identifier as their `tenant_id`.

For each API request, the branch-scope filter:

1. Resolves the organization from the authenticated account, or uses the configured public tenant for permitted anonymous requests.
2. Reads the requested branch from `X-Branch-Id` or the `branchId` query parameter.
3. Verifies the branch belongs to that organization and is active.
4. For non-Admin staff, verifies that the requested branch matches the staff member's assigned branch.
5. Enables the Hibernate tenant filter for the selected branch data.

Admin accounts can access all active branches in their organization. Non-Admin accounts are restricted to their assigned branch. User accounts remain organization-scoped rather than being filtered as branch records.

The branch color update endpoint is Admin-only. Colors are validated as six-digit hexadecimal values, normalized, checked for uniqueness within the organization, and stored in the database. Branch names are shown in English in both UI locales.

## 8. API design

All application APIs are under `/api`. The main endpoint groups are:

| Endpoint group | Purpose |
| --- | --- |
| `/auth` | CSRF token, login, session information, and logout. |
| `/branches` | List available branches; Admin-only branch color updates. |
| `/dashboard`, `/analytics` | Operational summaries and revenue analytics. |
| `/appointments`, `/availability`, `/turn-board` | Booking, availability, check-in, and queue operations. |
| `/invoices` | Checkout, invoice details, payments, and tips. |
| `/customers` | Customer records, history, and service photos. |
| `/services`, `/staff`, `/payroll` | Catalog, staffing, shifts, time clock, and payroll summaries. |
| `/gift-cards`, `/campaigns` | Gift cards and marketing campaign records. |
| `/ai/chat`, `/conversations` | Receptionist assistant and conversation history. |
| `/events` | Authenticated SSE update stream. |
| `/public/check-in`, `/public/time-clock/qr` | Public check-in and single-use QR time-clock actions. |

Protected write requests use the CSRF token issued by `/api/auth/csrf`. Branch-scoped requests use the `X-Branch-Id` request header. Public endpoints are limited to the flows configured as public in the security rules.

## 9. Key workflows

### Staff login and branch selection

1. The browser retrieves a CSRF token and submits credentials to `/api/auth/login`.
2. Spring Security validates the account and creates a session.
3. The UI loads the branches available to the account.
4. Admins may switch among organization branches. Staff receive only their assigned branch.
5. Subsequent business requests are filtered to the selected branch.

### Appointment booking and check-in

1. The UI checks service/staff availability for the requested time.
2. The application validates the booking and persists the appointment.
3. Check-in updates the appointment state and can place the customer on the service queue.
4. SSE notifies connected clients that salon data has changed.

### Checkout

1. Staff select one or more open appointments or enter a walk-in checkout.
2. The application calculates invoice lines, discounts, taxes, tips, and totals.
3. Payment entries and tip allocations are saved with the invoice.
4. Duplicate appointment checkout is prevented by application validation and database constraints.
5. A receipt can be printed from the saved invoice.

### Time-clock QR

1. An Admin creates a QR code for a staff member.
2. The server stores a hash of the token with an expiry time.
3. The staff member scans the code and submits it to the public QR time-clock endpoint.
4. The token is validated, consumed once, and the time entry is recorded.

## 10. Deployment and configuration

### Local development

Run with Java 17+ and Maven:

```bash
mvn spring-boot:run
```

The application listens on port `8080`. Local data is stored in the H2 file database under `data/`. Flyway applies migrations at startup; sample data is seeded in non-production profiles.

### Production

Activate the `prod` Spring profile. It configures PostgreSQL and secure CSRF cookies. Configure the database with:

- `DATABASE_URL`
- `DATABASE_USERNAME`
- `DATABASE_PASSWORD`
- Optional `DATABASE_POOL_SIZE` (default `20`)

If no Admin account exists, production startup requires `APP_BOOTSTRAP_ADMIN_EMAIL` and `APP_BOOTSTRAP_ADMIN_PASSWORD`; the initial password must be at least 12 characters. The bootstrap variables do not reset an existing Admin account.

Other relevant settings:

| Variable | Purpose | Default |
| --- | --- | --- |
| `APP_TIME_ZONE` | Application and JSON time zone | `America/Los_Angeles` |
| `APP_PUBLIC_BASE_URL` | Base URL included in time-clock QR links | `http://localhost:8080` |
| `APP_SECURE_COOKIES` | Mark the session cookie as secure for HTTPS deployments | `false` |
| `SERVICE_PHOTOS_DIRECTORY` | Photo storage directory | `./data/service-photos` |

Persistent database and photo storage, tested backups, and an HTTPS public base URL are required for production operation.

## 11. Security and operational considerations

- Use HTTPS in production and set secure cookie configuration appropriately.
- Keep bootstrap credentials and database credentials in a secret store or protected environment configuration; do not commit them.
- Back up both the relational database and the service-photo directory.
- Configure tax rules for the salon's location and services; the application does not determine legally applicable tax rates.
- Review local privacy, employment, payment, and marketing-consent requirements before production use.
- Monitor account lockouts, database availability, disk capacity, and photo-storage permissions.

## 12. Current limitations and future integrations

The following capabilities require further implementation or external provider configuration:

- Stripe, Square, or another payment gateway for card and wallet payments.
- SMS, email, and voice providers such as Twilio or SendGrid.
- External LLM integration and production conversational channels.
- Actual marketing campaign delivery and customer consent management.
- Customer accounts, OTP, appointment self-service, and online cancellation/rescheduling.
- Payroll compliance, tax configuration workflows, and production-grade reporting.

