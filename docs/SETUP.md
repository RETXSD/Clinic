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

Clinic operating hours are **08:00–22:00 WIB**. The schedule and booking pages, along with the Clinic Assistant, use `clinic.operating-hours` to display this information. Set `CLINIC_OPERATING_HOURS` to update the displayed hours. Appointment availability follows each doctor's schedule.

On Docker or cloud hosts the JVM time zone may be UTC, so clinic-day logic uses `clinic.timezone`; the database server time zone does not affect these date checks because dates are passed as query parameters.

Patient booking availability is shown for the next 14 days by default. Configure `clinic.booking.horizon-days` or `CLINIC_BOOKING_HORIZON_DAYS` to change the inclusive booking window. A patient may have up to 2 unpaid appointment bookings by default; configure `clinic.booking.max-unpaid-per-patient` or `CLINIC_BOOKING_MAX_UNPAID_PER_PATIENT` to change the limit.

Patients may cancel a confirmed paid appointment only when its start is at least 2 hours away by default. Set `clinic.cancel.cutoff-hours` or `CLINIC_CANCEL_CUTOFF_HOURS` to change the notice period; zero permits cancellation until the appointment start. Receptionists and system cleanup have no cutoff. Paid appointment cancellations create a tracked refund request; the clinic handles the money outside the app, then a receptionist marks the request as refunded. The app does not call a Midtrans refund API.

Patients may voluntarily reschedule a confirmed, paid appointment up to 2 times by default, only while its start is at least 2 hours away. Configure `clinic.reschedule.max-patient-changes` / `CLINIC_RESCHEDULE_MAX_PATIENT_CHANGES` (1–255; the count uses an unsigned tiny integer) and `clinic.reschedule.cutoff-hours` / `CLINIC_RESCHEDULE_CUTOFF_HOURS` (minimum 0). A move must use another available schedule with the same specialization. Unpaid appointments must be cancelled and booked again. Rescheduling does not change the appointment price or payment order; when paid, the queue entry is recreated for the new doctor and date. Forced moves do not use the patient's count or cutoff.

Administrators can record doctor time off for up to 60 days per range. Creating a range hides that doctor's dates from booking and puts affected upcoming confirmed or awaiting-payment appointments into rescheduling. Patients receive up to two available options, valid for 48 hours by default; they can also choose another available time. Configure `clinic.reschedule.offer-valid-hours` or `CLINIC_RESCHEDULE_OFFER_VALID_HOURS` to change offer validity (minimum 1 hour). Offers do not reserve capacity and are checked again when accepted.

The lifecycle job checks overdue confirmed appointments every 5 minutes by default, using the doctor's latest schedule end for that weekday plus a 30-minute grace period. If no schedule remains for that weekday, it uses the appointment's own end time. The job expires elapsed offers and automatically cancels unanswered reschedules after 14 days; paid appointments then get the normal tracked refund request. Configure `clinic.reschedule.grace-minutes` / `CLINIC_RESCHEDULE_GRACE_MINUTES` (minimum 0), `clinic.reschedule.auto-cancel-days` / `CLINIC_RESCHEDULE_AUTO_CANCEL_DAYS` (minimum 1), `clinic.reschedule.scan-interval-ms` / `CLINIC_RESCHEDULE_SCAN_INTERVAL_MS`, and `clinic.reschedule.job-enabled` / `CLINIC_RESCHEDULE_JOB_ENABLED`. Set `clinic.reschedule.job-enabled=false` to disable scheduled runs.

See [Appointment lifecycle](APPOINTMENT_LIFECYCLE.md) for the status transitions, payment/refund behavior, seat and queue effects, lock order, database guards, and all `clinic.*` defaults.

Cancellation and settlement processing lock rows in this order: payment order, appointment, schedule, then doctor. Keep that order in future workflows that need more than one of these locks.

## Request abuse protection

Login is locked for 15 minutes after 5 failed attempts for the same trimmed, case-insensitive username and client address within a 15-minute failure window. Separately, 30 failed attempts from one client IP across all usernames in that window lock the IP for the same duration. A successful login clears only that username-and-IP counter. Chat accepts 10 requests per authenticated user in each rolling 60-second window. Configure these defaults with `CLINIC_SECURITY_LOGIN_MAX_ATTEMPTS`, `CLINIC_SECURITY_LOGIN_MAX_ATTEMPTS_PER_IP`, `CLINIC_SECURITY_LOGIN_LOCK_MINUTES`, and `CLINIC_CHAT_RATE_LIMIT_PER_MINUTE`, or the Spring properties `clinic.security.login.max-attempts`, `clinic.security.login.max-attempts-per-ip`, `clinic.security.login.lock-minutes`, and `clinic.chat.rate-limit.per-minute`.

Both limiters are in memory, so their state is per application instance and resets when it restarts. Login identifies the client using `HttpServletRequest.getRemoteAddr()` and does not read `X-Forwarded-For`. Behind a reverse proxy, the per-IP limit applies to the proxy address unless a trusted proxy setup supplies the real client address. Configure `server.forward-headers-strategy=native` only with the server's trusted-proxy settings so untrusted clients cannot spoof forwarded addresses. Because many clients may share one proxy address, the per-IP threshold may need to be raised with `CLINIC_SECURITY_LOGIN_MAX_ATTEMPTS_PER_IP` in that deployment.

For a fresh install, execute `database/schema.sql`, then optionally load `database/seed.sql` for demo data. The schema is the final design: doctors have weekly schedules with a patient quota per time range, and appointments refer to a schedule on a concrete date. Fresh installs do not run migrations `003` through `012`.

The demo seeder creates login accounts `admin@clinic.test`, `receptionist@clinic.test`, `doctor@clinic.test`, `patient@clinic.test`, and `patient2@clinic.test`. The shared password is `password`. It also creates bookable doctor profiles for every seeded service specialization, sample medicines, and current appointment examples for awaiting payment, confirmed/queued, rescheduling with two offers, receptionist approval, completed with a prescription, and refund processing. Dates are based on the MySQL server's current date. Run it only in a disposable demo database; on a repeat run it rebuilds appointment rows tagged `DEMO-SEED:%` and removes their linked payment/pharmacy transactions, while restoring demo accounts/services and adding missing demo schedules. Never load demo data in production.

To load the demo data after creating the schema, run the MySQL client from the repository root:

```text
mysql -h localhost -P 3307 -u root -p
SOURCE database/seed.sql;
```

## AI assistant (DeepSeek)

The patient assistant calls the configured base URL plus `/chat/completions`, sends the configured model, and authenticates with `DEEPSEEK_API_KEY` as a Bearer key. Configure these values in `.env`:

```dotenv
DEEPSEEK_API_KEY=your-key
DEEPSEEK_BASE_URL=https://api.deepseek.com
DEEPSEEK_MODEL=deepseek-flash
```

When `DEEPSEEK_API_KEY` is blank, the assistant can still explain how to book using the built-in booking question. `deepseek.connect-timeout-seconds` defaults to 10 and `deepseek.read-timeout-seconds` defaults to 60. Configure `DEEPSEEK_CONNECT_TIMEOUT_SECONDS` or `DEEPSEEK_READ_TIMEOUT_SECONDS` to change them. Both values must be at least 1 second. After changing `.env`, restart the application. TODO: verify the current DeepSeek account steps and model availability with the provider.

### Clinic guidance and conversation history

ClinicIS answers standalone booking instructions locally. Other model requests include a guide to the patient portal, configured booking and payment rules, and a current snapshot of up to 40 active services and 40 active doctors with up to three upcoming openings per doctor. The snapshot includes patient-visible service names, specialties, prices and doctor names. It excludes patient records, individual appointments and account identifiers. Always verify availability under **Book → Show availability**. Chat cannot make or change bookings.

The browser keeps messages in `sessionStorage` for the current tab and login. Navigating between pages restores the conversation, including booking links and emergency notices. Refreshing the assistant page, selecting **Reset chat** or signing out clears the history. Leaving during a request interrupts that reply. If browser storage is blocked, the chat works only on the current page. The server forwards only user messages from the last eight history entries alongside the new question. Patients should avoid entering personal details.

### Assistant output contract

The model must return a JSON object with `answer` (required, trimmed, at most 1,500 characters), `urgency` (`EMERGENCY`, `URGENT`, `ROUTINE`, or `INFO`), and `recommended_specialization` (a `Specialization` enum name or `null`). Unknown extra fields are ignored; invalid urgency becomes `INFO`, and an unknown specialization becomes `null`.

`EMERGENCY` means life-threatening now, `URGENT` means care is needed within 24 hours, `ROUTINE` means book a normal visit, and `INFO` means a general question. Blank, invalid, or unusable JSON content is retried once; if the retry is still invalid, the service returns a safe generic failure. HTTP and connection failures are not retried. Keyword-detected emergencies always override model urgency, and the fixed CPR response remains an emergency response.

## Midtrans sandbox

The app selects Midtrans production endpoints only when `MIDTRANS_MODE=production`; other values select sandbox endpoints. For sandbox use, configure a sandbox server key and keep the mode as `sandbox`:

```dotenv
MIDTRANS_MODE=sandbox
MIDTRANS_SERVER_KEY=your-sandbox-server-key
CLINIC_PUBLIC_URL=https://your-public-host
```

`midtrans.read-timeout-seconds` defaults to 20; set `MIDTRANS_READ_TIMEOUT_SECONDS` to change it (minimum 1 second). The sandbox and production API base URLs are selected from `MIDTRANS_MODE`; `midtrans.snap-base-url` and `midtrans.api-base-url` default to the URLs for that mode. `MIDTRANS_SNAP_BASE_URL` and `MIDTRANS_API_BASE_URL` can override the Snap and status API URLs when needed, such as for local HTTP testing.

`CLINIC_PUBLIC_URL` is used to form the checkout finish callback to `/patient/transactions`. The app does not register a notification URL with Midtrans automatically. In the Midtrans sandbox settings, configure the Payment Notification URL as:

```text
https://your-public-host/api/midtrans/notifications
```

The corresponding endpoint is `POST /api/midtrans/notifications`. It is permitted by Spring Security and excluded from CSRF checks so Midtrans can call it. The host must be reachable by the payment provider. TODO: verify the current dashboard menu names and sandbox credential issuance steps in Midtrans documentation.

Payment expiry defaults to 60 minutes and is configured by `clinic.payments.expiry-minutes` or `CLINIC_PAYMENTS_EXPIRY_MINUTES`. The Midtrans Snap expiry and unpaid-order cleanup use the same value and must stay in sync. Before cancelling an unpaid order with a `PENDING` attempt, cleanup asks Midtrans for its current transaction status. The cleanup job waits 60 seconds after application startup before its first run by default; configure `clinic.payments.cleanup-initial-delay-ms` to change that delay.

For a prescription paid at the counter, create the invoice first. After receiving the full amount and handing over the medicines, the receptionist selects **Done with cash**. This records the existing order as paid in cash, deducts the stock and completes the prescription in one transaction. An unresolved online payment blocks the cash action. Verify its status before accepting cash.

Keep the server key private and do not commit `.env`.

## Existing database migrations

For an existing ClinicIS database starting before migration `002`, execute these scripts once and in order:

1. `database/migrations/002_commerce.sql`
2. `database/migrations/003_appointment_slots.sql`
3. `database/migrations/004_specialist_services.sql`
4. `database/migrations/005_doctor_schedule_slots.sql`
5. `database/migrations/006_drop_appointment_slots.sql`
6. `database/migrations/007_queue_number_guard.sql`
7. `database/migrations/008_booking_guards.sql`
8. `database/migrations/009_cancellation_and_refunds.sql`
9. `database/migrations/010_reschedule_count.sql`
10. `database/migrations/011_time_off_and_offers.sql`
11. `database/migrations/012_payment_callbacks.sql`

Run each SQL file using your MySQL client. Back up the database first. The scripts contain `USE clinic;`, so they target the `clinic` database. Migration `003` follows `002`, `004` follows `003`, `005` follows `004`, `006` follows `005` after schedule-based booking is in use, `007` follows `006`, and `008` follows `007`, with `009` following `008`, `010` following `009`, `011` following `010`, and `012` following `011`.

**Do not rerun a migration that has already been applied.** The scripts are marked to run once, and include `ALTER TABLE` statements that will fail if their changes already exist. Check the database state before applying anything again. TODO: confirm the schema version of databases created outside the migration sequence before choosing which scripts to apply.

Migration `006` destructively removes the old clinic-wide `appointment_slots` table and `appointments.slot_id`. Back up first. Before running the migration, run the verification query shown at the top of `006_drop_appointment_slots.sql`; continue only if its result is `0`.

Before running migration `007`, run both verification queries shown in its header and continue only if both return no rows. It stores each queue row's doctor and date and adds a unique key to guard queue numbers per doctor per day. A future reschedule that moves an appointment to another doctor or date must also update its queue row.

Before running migration `008`, run the verification query in its header and continue only if it returns no rows. Migration `008` adds seat numbers and unique keys that guard both schedule capacity and one active booking per patient for a schedule and date. Booking uses three layers: business validation, a schedule row lock held in a transaction, and database unique keys.

Migration `009` adds cancellation metadata, appointment event history and refund tracking. Run it once after `008`; it adds `cancelled_at`, `cancelled_by`, `cancel_reason`, refund state/timestamps, and the `appointment_events` table.

Migration `010` adds the `reschedule_count` used to enforce each patient's voluntary reschedule limit. Run it once after `009`.

Migration `011` adds doctor time-off ranges, forced-reschedule reasons/timestamps and expiring patient offers. Run it once after `010`.

Migration `012` creates `payment_callbacks`, a metadata-only audit trail for Midtrans notifications. It stores the gateway order id, transaction/status values, signature validity, outcome, remote address, and received time; it does not store the signature or request body. Run it once after `011`.

## Session and cookie settings

Sessions expire after 30 minutes of inactivity. Selecting **Remember me for 3 days** at sign-in also sets a signed `remember-me` cookie for 72 hours. On a private device, this lets the user reopen the site after closing the browser or losing the session. Leave it unchecked on shared devices. Sign out clears both cookies in that browser. Changing the password invalidates previous remember-me cookies. Existing authenticated sessions have their own timeout.

Both cookies use `SameSite=Lax` and `HttpOnly`. Set `SESSION_COOKIE_SECURE=true` when serving the application over HTTPS, including behind a reverse proxy. The default is `false` for local HTTP development.

Set `CLINIC_REMEMBER_ME_KEY` to a private, randomly generated value (at least 32 random bytes, Base64 encoded) in the local ignored `.env` file or deployment secrets. Keep it stable across restarts and share it only among instances of the same deployment. If left blank, Spring generates a temporary key at startup. Restarting with a new key invalidates earlier remember-me cookies. Never commit the key.

## Security notes

Keep `MIDTRANS_SERVER_KEY`, `DEEPSEEK_API_KEY`, database credentials, and session configuration in environment variables or a local ignored `.env`; never commit them. Midtrans logs include only callback reason, gateway order id, transaction status, order state, remote address, and gateway call/exception class. DeepSeek logs contain status codes or exception class names and the configured model. The application never logs the Midtrans server key, Authorization header, callback signature, raw request body, patient name, or patient email. Callback audit rows also omit the request body and signature.

The `active_booking_key` generated column in migration `008` must be `VIRTUAL`: referential actions such as `ON DELETE CASCADE` and `ON DELETE SET NULL` are not allowed on base columns of a `STORED` generated column by newer MySQL/MariaDB versions. If an earlier run failed after `seat_no` was added but before `active_booking_key` was added, run only this repair statement:

```sql
ALTER TABLE appointments ADD COLUMN active_booking_key VARCHAR(40) GENERATED ALWAYS AS (IF(schedule_id IS NULL OR status='CANCELLED', NULL, CONCAT(patient_id, ':', schedule_id, ':', `date`))) VIRTUAL AFTER status, ADD UNIQUE KEY uq_appointment_seat (schedule_id, date, seat_no), ADD UNIQUE KEY uq_active_patient_slot (active_booking_key);
```

If the old `STORED` version of migration `008` already succeeded (possible on MariaDB 10.4), replace that generated column with the `VIRTUAL` version:

```sql
ALTER TABLE appointments DROP INDEX uq_active_patient_slot, DROP COLUMN active_booking_key;
ALTER TABLE appointments
    ADD COLUMN active_booking_key VARCHAR(40) GENERATED ALWAYS AS
        (IF(schedule_id IS NULL OR status='CANCELLED', NULL,
            CONCAT(patient_id, ':', schedule_id, ':', `date`))) VIRTUAL AFTER status,
    ADD UNIQUE KEY uq_active_patient_slot (active_booking_key);
```

Tested on MySQL 8.0.46 and MariaDB 10.11 (full migration chain) and MariaDB 10.4.32 (constraint probe); STORED is rejected by the newer engines, VIRTUAL is accepted by all.

Each doctor schedule has a patient quota (default 10) for that doctor's weekday and time range. The patient selects a service first, then chooses an available schedule on a concrete date from active doctors with the service's specialization. Remaining capacity is the schedule quota minus non-cancelled appointments for that schedule and date.

In **Admin → Doctors → Schedule**, use **Edit** to change a row's weekday or hours. Upcoming appointments or open reschedule offers block an edit. **Copy hours** copies one day's time ranges to the selected weekdays with the default quota of 10. Identical ranges are skipped, and a conflicting range prevents the entire copy.

## MySQL concurrency tests

The real-MySQL concurrency tests are skipped unless `CLINIC_IT_DB_URL` is set. Create an empty disposable database named `clinic_it`, then set `CLINIC_IT_DB_URL`, `CLINIC_IT_DB_USER`, and `CLINIC_IT_DB_PASSWORD` for a MySQL account with permission to create and drop tables in that database. The test setup checks that the selected database name ends in `_it`, drops its tables, and rebuilds them from `database/schema.sql`; do not point it at a database containing data you need.

In PowerShell, run:

```powershell
$env:CLINIC_IT_DB_URL = "jdbc:mysql://localhost:3306/clinic_it"
$env:CLINIC_IT_DB_USER = "your-test-user"
$env:CLINIC_IT_DB_PASSWORD = "your-test-password"
.\mvnw.cmd test "-Dtest=*ConcurrencyTest"
```

In bash, run:

```bash
export CLINIC_IT_DB_URL='jdbc:mysql://localhost:3306/clinic_it'
export CLINIC_IT_DB_USER='your-test-user'
export CLINIC_IT_DB_PASSWORD='your-test-password'
./mvnw test '-Dtest=*ConcurrencyTest'
```

Without `CLINIC_IT_DB_URL`, these `*ConcurrencyTest` classes are skipped, so the regular test suite does not require MySQL.
