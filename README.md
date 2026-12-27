# Nail Studio — AI 360 CX

A responsive nail salon management application built with Java 17 and Spring Boot. The interface supports Vietnamese and English, with the selected language saved in the browser.

The default business settings use USD and the `America/Los_Angeles` time zone. Local development uses an H2 file database; the production profile uses PostgreSQL and Flyway migrations.

## Features

### Salon operations

- Dashboard with daily activity and revenue summaries.
- Appointment booking, availability checks, staff assignment, status updates, walk-ins, and check-in.
- Live service queue updates over Server-Sent Events (SSE).
- Service catalog and pricing management.

### Payments and customer management

- Invoices for one or more appointments, with discounts, extra charges, tax, loyalty redemption, and split cash/gift-card payments.
- Tip allocation by technician and duplicate-checkout protection.
- Customer profiles, service and invoice history, preferences, allergy notes, loyalty points, and service photos.
- Gift card issuance and balance redemption.
- PNG/JPEG uploads are validated and normalized before storage; the maximum upload size is 5 MB.

### Staff and growth

- Staff skills, day-by-day shift scheduling, and availability checks.
- PIN-based time clock and one-time QR clock-in/out codes that expire after two minutes.
- Payroll summaries for recorded hours, paid service revenue, tips, and commissions, with CSV export.
- Printable receipts.
- Marketing segments and draft/scheduled campaigns.
- AI receptionist demo for basic FAQs, structured appointment requests, conversation history, and receptionist handoff.

## Multi-branch support

The application starts with three branches: **Main Branch**, **Branch 2**, and **Branch 3**. Branch names stay in English in both interface languages.

- Appointment, customer, staff, service, invoice, gift card, time-clock, marketing, and CRM data are isolated by branch.
- Admins can switch branches from the sidebar. Staff accounts are restricted to their assigned branch.
- Admins can choose a unique color for each branch using the color control beside the branch selector. Colors are saved and shared with other users in the same tenant.
- The main branch retains the existing salon data.

## Requirements

- Java 17 or newer
- Maven

## Run locally

Set credentials for the initial Admin account before the first run. The password must contain at least 12 characters. These values are used only when the database does not already contain an Admin account.

```bash
export APP_BOOTSTRAP_ADMIN_EMAIL="owner@example.com"
export APP_BOOTSTRAP_ADMIN_PASSWORD="replace-with-a-unique-password"
mvn spring-boot:run
```

Open [http://localhost:8080](http://localhost:8080).

On first startup, Flyway creates or updates the schema and the non-production profile adds sample salon data. The local H2 database is stored under `data/`; service photos default to `data/service-photos/`.

Run the test suite with:

```bash
mvn test
```

## Configuration

| Variable | Purpose | Default |
| --- | --- | --- |
| `APP_BOOTSTRAP_ADMIN_EMAIL` | Email for the initial Admin account | Not set |
| `APP_BOOTSTRAP_ADMIN_PASSWORD` | Password for the initial Admin account; at least 12 characters | Not set |
| `APP_TIME_ZONE` | Application and JSON time zone | `America/Los_Angeles` |
| `APP_PUBLIC_BASE_URL` | Public URL used in time-clock QR links | `http://localhost:8080` |
| `SERVICE_PHOTOS_DIRECTORY` | Directory for uploaded service photos | `./data/service-photos` |
| `APP_SECURE_COOKIES` | Mark the session cookie as secure; set to `true` for HTTPS deployments | `false` |

## Production deployment

Activate the production profile with `SPRING_PROFILES_ACTIVE=prod`. Configure the PostgreSQL connection before startup:

| Variable | Purpose |
| --- | --- |
| `DATABASE_URL` | PostgreSQL JDBC URL |
| `DATABASE_USERNAME` | Database user |
| `DATABASE_PASSWORD` | Database password |
| `DATABASE_POOL_SIZE` | Maximum connection-pool size; defaults to `20` |

Production startup requires an existing Admin account or the initial Admin environment variables. Before opening the application to customers:

- Set `APP_PUBLIC_BASE_URL` to the public HTTPS URL so QR time-clock links point to the correct server.
- Configure the salon address and applicable tax rules. Do not use a 0% tax rate for production invoices unless it is legally correct.
- Configure persistent storage and backups for the database and service photos.
- Review local privacy, employment, payment, and marketing-consent requirements.

## Demo behavior and integrations

- Demo pricing is in USD. Customers earn 1 loyalty point per $10 spent; 100 points can be redeemed for $10.
- Card payments, Apple Pay, and Google Pay are not connected; card transactions are rejected. Cash and gift cards are supported.
- SMS, email, voice, external AI/LLM, and campaign delivery require provider accounts and credentials. The current demo does not send messages or place calls.
- The AI receptionist supports basic local demo flows; it is not a 24/7 external messaging or voice service.
- Customer accounts, OTP login, self-service history, and appointment rescheduling/cancellation are not implemented.
- Payroll is a management summary, not a replacement for a legally compliant payroll system.

## API overview

REST endpoints are served under `/api`. Main resources include:

`/auth`, `/branches`, `/dashboard`, `/analytics`, `/appointments`, `/availability`, `/turn-board`, `/invoices`, `/customers`, `/services`, `/staff`, `/payroll`, `/gift-cards`, `/campaigns`, `/ai/chat`, `/conversations`, and `/events` (SSE).
