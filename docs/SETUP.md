# Setup Guide

## Local configuration

The application imports an optional `.env` file from the project root. Start from the example and replace the placeholder credentials:

```powershell
Copy-Item .env.example .env
```

```bash
cp .env.example .env
```

The `.env` file is excluded from Git. The `dev` profile uses `jdbc:mysql://localhost:3307/clinic`, username `root`, and an empty database password unless `DB_URL`, `DB_USERNAME`, or `DB_PASSWORD` overrides them. To run locally, set `SPRING_PROFILES_ACTIVE=dev` as shown in the README.

The default configuration requires `DB_USERNAME` and `DB_PASSWORD` to be supplied. `DB_URL` defaults to `jdbc:mysql://localhost:3307/clinic`, and `PORT` defaults to `8081`.

Clinic-local dates and times use the `clinic.timezone` property, which defaults to `Asia/Jakarta`. Set `CLINIC_TIMEZONE` to override it.

On Docker or cloud hosts the JVM time zone may be UTC, so clinic-day logic uses `clinic.timezone`; the database server time zone does not affect these date checks because dates are passed as query parameters.

Patient booking availability is shown for the next 14 days by default. Configure `clinic.booking.horizon-days` or `CLINIC_BOOKING_HORIZON_DAYS` to change the inclusive booking window. A patient may have up to 2 unpaid appointment bookings by default; configure `clinic.booking.max-unpaid-per-patient` or `CLINIC_BOOKING_MAX_UNPAID_PER_PATIENT` to change the limit.

## Request abuse protection

Login is locked for 15 minutes after 5 failed attempts for the same trimmed, case-insensitive username and client address within a 15-minute failure window. Separately, 30 failed attempts from one client IP across all usernames in that window lock the IP for the same duration. A successful login clears only that username-and-IP counter. Chat accepts 10 requests per authenticated user in each rolling 60-second window. Configure these defaults with `CLINIC_SECURITY_LOGIN_MAX_ATTEMPTS`, `CLINIC_SECURITY_LOGIN_MAX_ATTEMPTS_PER_IP`, `CLINIC_SECURITY_LOGIN_LOCK_MINUTES`, and `CLINIC_CHAT_RATE_LIMIT_PER_MINUTE`, or the Spring properties `clinic.security.login.max-attempts`, `clinic.security.login.max-attempts-per-ip`, `clinic.security.login.lock-minutes`, and `clinic.chat.rate-limit.per-minute`.

Both limiters are in memory, so their state is per application instance and resets when it restarts. Login identifies the client using `HttpServletRequest.getRemoteAddr()` and does not read `X-Forwarded-For`. Behind a reverse proxy, the per-IP limit applies to the proxy address unless a trusted proxy setup supplies the real client address. Configure `server.forward-headers-strategy=native` only with the server's trusted-proxy settings so untrusted clients cannot spoof forwarded addresses. Because many clients may share one proxy address, the per-IP threshold may need to be raised with `CLINIC_SECURITY_LOGIN_MAX_ATTEMPTS_PER_IP` in that deployment.

For a fresh install, execute `database/schema.sql`, then optionally load `database/seed.sql` for demo data. The schema is the final design: doctors have weekly schedules with a patient quota per time range, and appointments refer to a schedule on a concrete date. Fresh installs do not run migrations `003`–`006`.

## AI assistant (DeepSeek)

The patient assistant calls the configured base URL plus `/chat/completions`, sends the configured model, and authenticates with `DEEPSEEK_API_KEY` as a Bearer key. Configure these values in `.env`:

```dotenv
DEEPSEEK_API_KEY=your-key
DEEPSEEK_BASE_URL=https://api.deepseek.com
DEEPSEEK_MODEL=deepseek-flash
```

When `DEEPSEEK_API_KEY` is blank, the assistant reports that it is not configured. After changing `.env`, restart the application. TODO: verify the current DeepSeek account steps and model availability with the provider; those details are outside this repository.

## Midtrans sandbox

The app selects Midtrans production endpoints only when `MIDTRANS_MODE=production`; other values select sandbox endpoints. For sandbox use, configure a sandbox server key and keep the mode as `sandbox`:

```dotenv
MIDTRANS_MODE=sandbox
MIDTRANS_SERVER_KEY=your-sandbox-server-key
CLINIC_PUBLIC_URL=https://your-public-host
```

`CLINIC_PUBLIC_URL` is used to form the checkout finish callback to `/patient/transactions`. The app does not register a notification URL with Midtrans automatically. In the Midtrans sandbox settings, configure the Payment Notification URL as:

```text
https://your-public-host/api/midtrans/notifications
```

The corresponding endpoint is `POST /api/midtrans/notifications`. It is permitted by Spring Security and excluded from CSRF checks so Midtrans can call it. The host must be reachable by the payment provider. TODO: verify the current dashboard menu names and sandbox credential issuance steps in Midtrans documentation.

Payment expiry defaults to 60 minutes and is configured by `clinic.payments.expiry-minutes` or `CLINIC_PAYMENTS_EXPIRY_MINUTES`. The Midtrans Snap expiry and unpaid-order cleanup use the same value and must stay in sync. Before cancelling an unpaid order with a `PENDING` attempt, cleanup asks Midtrans for its current transaction status.

Keep the server key private and do not commit `.env`.

## Existing database migrations

For an existing ClinicIS database starting before migration `002`, execute these scripts once and in order:

1. `database/migrations/002_commerce.sql`
2. `database/migrations/003_appointment_slots.sql`
3. `database/migrations/004_specialist_services.sql`
4. `database/migrations/005_doctor_schedule_slots.sql`
5. `database/migrations/006_drop_appointment_slots.sql`

Run each SQL file using your MySQL client. Back up the database first. The scripts contain `USE clinic;`, so they target the `clinic` database. Migration `003` follows `002`, `004` follows `003`, `005` follows `004`, and `006` follows `005` after schedule-based booking is in use.

**Do not rerun a migration that has already been applied.** The scripts are marked to run once, and include `ALTER TABLE` statements that will fail if their changes already exist. Check the database state before applying anything again. TODO: confirm the schema version of databases created outside the migration sequence before choosing which scripts to apply.

Migration `006` destructively removes the old clinic-wide `appointment_slots` table and `appointments.slot_id`. Back up first. Before running the migration, run the verification query shown at the top of `006_drop_appointment_slots.sql`; continue only if its result is `0`.

Each doctor schedule has a patient quota (default 10) for that doctor's weekday and time range. The patient selects a service first, then chooses an available schedule on a concrete date from active doctors with the service's specialization. Remaining capacity is the schedule quota minus non-cancelled appointments for that schedule and date.
