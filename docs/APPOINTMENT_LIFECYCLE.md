# Appointment lifecycle

This document describes the appointment and payment behavior implemented by the application. New patient bookings use doctor schedules; there are no clinic-wide appointment slots.

## Statuses and transitions

| Status | Meaning | Allowed transitions and triggers |
|---|---|---|
| `PENDING` | Legacy initial state. The current patient booking flow creates `APPROVED_AWAITING_PAYMENT` directly. | `CANCELLED` by the patient, receptionist, or system cancellation service. No current web action promotes this legacy state. |
| `APPROVED_AWAITING_PAYMENT` | A schedule and seat have been selected; payment is outstanding. | `CONFIRMED` after verified payment settlement/capture; `PENDING_RESCHEDULE` when an administrator records doctor time off or when the end-of-day job finds an overdue confirmed visit (the job normally considers `CONFIRMED` only); `CANCELLED` by the patient or receptionist, or by payment cleanup when the unpaid order expires or becomes terminal. |
| `CONFIRMED` | Payment succeeded and the appointment is awaiting the consultation. | `DONE` when the assigned doctor saves the medical record; `PENDING_RESCHEDULE` when an administrator records doctor time off or the system job finds the visit still confirmed after the doctor's workday plus grace; `CANCELLED` by the patient within the cancellation cutoff or by the receptionist/system. A patient can also move it to another available schedule while the voluntary reschedule limit and cutoff allow. |
| `PENDING_RESCHEDULE` | The clinic needs the patient to choose another time. The original seat and queue row are released. | `CONFIRMED` (paid) or `APPROVED_AWAITING_PAYMENT` (unpaid) when the patient accepts an offer or chooses another available slot. `CANCELLED` by the patient or receptionist, or automatically by the system after the unanswered-reschedule period. |
| `DONE` | The doctor saved the consultation record. | Terminal. The end-of-day job also skips an appointment whose queue row is already `DONE`. |
| `CANCELLED` | The appointment was cancelled. | Terminal. A late verified payment can still change its payment order to `PAID` and request a refund, but does not reopen or confirm the appointment. |

The status is rechecked while holding the appointment row lock before forced rescheduling or unanswered-reschedule cancellation. A patient may ignore the two suggested offers and choose any available slot from the booking page while the appointment is `PENDING_RESCHEDULE`.

## Payment and refund behavior

- Booking creates an `APPROVED_AWAITING_PAYMENT` appointment and an unpaid payment order. The assigned seat remains occupied while payment is pending.
- A verified Midtrans settlement/capture changes the order to `PAID`, confirms an awaiting-payment appointment, and creates its queue entry.
- If an unpaid order expires or reaches a terminal payment state, cleanup cancels the appointment and its order. No refund is requested for an unpaid order.
- Cancelling a paid appointment sets `refund_status=REQUESTED` once. The clinic handles the money outside the app; a receptionist marks the request `REFUNDED` after processing it. The application does not call a Midtrans refund API.
- If a verified payment arrives after cancellation, the payment order becomes `PAID` and a refund request is recorded. The cancelled appointment remains cancelled and gets no queue entry.
- Rescheduling a paid appointment preserves its payment, moves its seat, and recreates its queue entry for the new doctor and date. A forced reschedule by itself does not request a refund.
- If a patient does not respond to a forced reschedule, the system cancels through the normal cancellation service. A paid appointment then gets a refund request; an unpaid appointment's order is cancelled.

## Seats, queues, and database guards

A schedule row defines a doctor's weekday and time range; a bookable slot is that schedule on a specific date. Each active appointment occupies one `seat_no` within the schedule quota. `PENDING_RESCHEDULE` and `CANCELLED` appointments have `seat_no=NULL`, so they release capacity. A completed appointment remains part of that day's occupied schedule history.

After payment, a queue row receives the next number for its doctor and date. Cancelling or moving an appointment removes its old queue row; moving a paid appointment creates a queue row for the new doctor and date. The end-of-day job skips appointments whose queue row is already `DONE`.

The database and service layer reinforce these rules:

- `uq_appointment_seat` prevents two appointments from owning the same schedule, date, and seat number.
- `uq_active_patient_slot` uses the virtual generated `active_booking_key` to prevent the same patient from holding two non-cancelled appointments for one schedule and date.
- `uq_queue_doctor_date_number` prevents duplicate queue numbers for a doctor and date.
- Refund requests use a conditional update from `NONE` to `REQUESTED`, so repeat cancellation/payment handling does not create the request twice.
- Booking validates remaining capacity, locks the schedule row in a transaction, and uses the seat unique key as the final database guard.

Workflows that need these row locks follow this order: **payment order -> appointment -> schedule -> doctor**. Doctor time-off creation locks the doctor's schedule rows, commits the time-off range, then starts each forced reschedule in a separate transaction.

## End-of-day and unanswered-reschedule jobs

The end-of-day job scans confirmed appointments through the clinic's current date. For today's appointments, the threshold is the latest end time among that doctor's schedules for that weekday plus the grace period. If there is no schedule for that weekday, it uses the appointment's own end time plus grace. Earlier dates are overdue immediately. A still-confirmed appointment whose queue is not `DONE` is moved to `PENDING_RESCHEDULE` with reason `NOT_EXAMINED`, and the patient receives offers and a notification.

The same job expires elapsed offers and cancels `PENDING_RESCHEDULE` appointments whose request timestamp is older than the configured response period. Each appointment is processed independently; one failure does not stop the rest of a run. The scheduled job is enabled by default and is disabled in test profiles.

## `clinic.*` defaults

| Property | Default | Purpose |
|---|---:|---|
| `clinic.timezone` | `Asia/Jakarta` | Clinic-local dates and times. |
| `clinic.operating-hours` | `08:00–22:00` | Opening hours displayed in clinic-local time. Bookable slots and working-day deadlines follow the doctor's schedule. |
| `clinic.security.login.max-attempts` | `5` | Failed login attempts per email and client IP before lockout. |
| `clinic.security.login.max-attempts-per-ip` | `30` | Failed login attempts across emails before an IP lockout. |
| `clinic.security.login.lock-minutes` | `15` | Login lock duration and failure window. |
| `clinic.chat.rate-limit.per-minute` | `10` | Chat requests per authenticated patient in a rolling minute. |
| `clinic.booking.horizon-days` | `14` | Inclusive number of days shown for booking. |
| `clinic.booking.max-unpaid-per-patient` | `2` | Awaiting-payment appointment limit per patient. |
| `clinic.cancel.cutoff-hours` | `2` | Minimum notice for patient cancellation of a confirmed appointment. |
| `clinic.reschedule.max-patient-changes` | `2` | Voluntary patient reschedule limit. |
| `clinic.reschedule.cutoff-hours` | `2` | Minimum notice for voluntary rescheduling. |
| `clinic.reschedule.offer-valid-hours` | `48` | Validity of each offered replacement slot. |
| `clinic.reschedule.grace-minutes` | `30` | Grace after the doctor's working-day end before an unexamined appointment is rescheduled; minimum `0`. |
| `clinic.reschedule.auto-cancel-days` | `14` | Unanswered-reschedule age before automatic cancellation; minimum `1` day. |
| `clinic.reschedule.scan-interval-ms` | `300000` | Scheduled job delay between scans (5 minutes). |
| `clinic.reschedule.job-enabled` | `true` | Enables the scheduled reschedule lifecycle job. |
| `clinic.payments.expiry-minutes` | `60` | Midtrans expiry and unpaid-order cleanup cutoff. |
| `clinic.payments.reservation-cleanup-ms` | `900000` | Delay between unpaid-order cleanup runs (15 minutes). |

The reschedule job can be controlled with `CLINIC_RESCHEDULE_GRACE_MINUTES`, `CLINIC_RESCHEDULE_AUTO_CANCEL_DAYS`, `CLINIC_RESCHEDULE_SCAN_INTERVAL_MS`, and `CLINIC_RESCHEDULE_JOB_ENABLED`.
