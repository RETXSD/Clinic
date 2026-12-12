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

## Request abuse protection

Login is locked for 15 minutes after 5 failed attempts for the same trimmed, case-insensitive username and client address within a 15-minute failure window. Chat accepts 10 requests per authenticated user in each rolling 60-second window. Override these defaults with `CLINIC_SECURITY_LOGIN_MAX_ATTEMPTS`, `CLINIC_SECURITY_LOGIN_LOCK_MINUTES`, and `CLINIC_CHAT_RATE_LIMIT_PER_MINUTE`, or with the Spring properties `clinic.security.login.max-attempts`, `clinic.security.login.lock-minutes`, and `clinic.chat.rate-limit.per-minute`.

Both limiters are in memory, so their state is per application instance and resets when it restarts. Login identifies the client using `HttpServletRequest.getRemoteAddr()` and does not read `X-Forwarded-For`. Behind a reverse proxy, requests may all appear to come from the proxy address unless the trusted server/proxy setup supplies the actual client address to the application; forwarded headers are not trusted by this limiter.

For a new database, execute `database/schema.sql`. It creates the current application schema, including appointment slots, clinic services, and payment tables. For an existing database, use the migrations below instead.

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

Keep the server key private and do not commit `.env`.

## Existing database migrations

For an existing ClinicIS database that has not yet received these changes, execute these scripts once and in order:

1. `database/migrations/002_commerce.sql`
2. `database/migrations/003_appointment_slots.sql`
3. `database/migrations/004_specialist_services.sql`

Run each SQL file using your MySQL client. The scripts contain `USE clinic;`, so they target the `clinic` database. Migration `003` follows `002`, and migration `004` follows both `002` and `003`.

**Do not rerun a migration that has already been applied.** The scripts are marked to run once, and include `ALTER TABLE` statements that will fail if their changes already exist. Check the database state before applying anything again. TODO: confirm the schema version of databases created outside the migration sequence before choosing which scripts to apply.
