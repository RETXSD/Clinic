# Role-based access control

The application checks access in layers: URL role rules, method permissions, resource ownership policies, and service-level ownership/business checks. Authorities are built from the authenticated user's role; no permission table is stored in the database.

## Roles and permissions

| Role | Permissions |
| --- | --- |
| ADMIN | `USER_MANAGE`, `DOCTOR_MANAGE`, `SCHEDULE_MANAGE`, `TIME_OFF_MANAGE`, `MEDICINE_MANAGE`, `SERVICE_MANAGE`, `SERVICE_PRICE_EDIT`, `PAYMENT_AUDIT_VIEW`, `PROFILE_EDIT_OWN` |
| RECEPTIONIST | `APPOINTMENT_CANCEL_ANY`, `QUEUE_MANAGE`, `PRESCRIPTION_PROCESS`, `TRANSACTION_VIEW`, `REFUND_PROCESS`, `PROFILE_EDIT_OWN` |
| DOCTOR | `RECORD_WRITE_ASSIGNED`, `PROFILE_EDIT_OWN` |
| PATIENT | `APPOINTMENT_BOOK`, `APPOINTMENT_CANCEL_OWN`, `APPOINTMENT_RESCHEDULE_OWN`, `TRANSACTION_VIEW`, `PAYMENT_OWN`, `ASSISTANT_USE`, `PROFILE_EDIT_OWN` |

ADMIN has no clinical action permissions. Receptionist, doctor, and patient roles receive no administration permissions. `PAYMENT_AUDIT_VIEW` is ADMIN-only and grants read-only access to callback metadata.

## Endpoint matrix

Every MVC handler is listed. For read pages marked `URL role`, the matching `/admin/**`, `/receptionist/**`, `/doctor/**`, or `/patient/**` URL rule is the endpoint's role check; action and resource-specific endpoints also require the method permission shown below.

| Method | Path | Role | Permission | Ownership policy |
| --- | --- | --- | --- | --- |
| GET | `/` | Public | — | — |
| GET | `/login` | Public | — | — |
| POST | `/login` | Public | — | Spring Security form-login endpoint; successful authentication rotates the session id. |
| GET | `/register` | Public | — | — |
| POST | `/register` | Public | — | Registration creates a PATIENT account only. |
| GET | `/error/403` | Public | — | — |
| POST | `/logout` | Public (if a session exists) | CSRF token | Spring Security invalidates the session and clears the session cookie. |
| POST | `/api/midtrans/notifications` | Public callback | Gateway signature, order, amount, and verified status validation | Gateway order id and payment amount are checked by `PaymentOrderService`. |
| GET | `/admin/dashboard` | ADMIN | URL role | — |
| GET | `/admin/users` | ADMIN | URL role | — |
| POST | `/admin/users/create` | ADMIN | `USER_MANAGE` | — |
| POST | `/admin/users/{id}/delete` | ADMIN | `USER_MANAGE` | — |
| GET | `/admin/doctors` | ADMIN | URL role | — |
| GET | `/admin/doctors/{id}/schedules` | ADMIN | `SCHEDULE_MANAGE` | Schedule rows are scoped to the doctor id. |
| POST | `/admin/doctors/{id}/schedules/create` | ADMIN | `SCHEDULE_MANAGE` | Schedule rows are scoped to the doctor id. |
| POST | `/admin/doctors/{id}/schedules/{scheduleId}/quota` | ADMIN | `SCHEDULE_MANAGE` | Schedule must belong to the doctor id. |
| POST | `/admin/doctors/{id}/schedules/{scheduleId}/edit` | ADMIN | `SCHEDULE_MANAGE` | Schedule must belong to the doctor id. Upcoming appointments or open reschedule offers block changing its hours. |
| POST | `/admin/doctors/{id}/schedules/copy` | ADMIN | `SCHEDULE_MANAGE` | Source and destination weekdays are scoped to the same doctor. |
| POST | `/admin/doctors/{id}/schedules/{scheduleId}/delete` | ADMIN | `SCHEDULE_MANAGE` | Schedule must belong to the doctor id. |
| GET | `/admin/doctors/{id}/time-off` | ADMIN | `TIME_OFF_MANAGE` | Time-off rows are scoped to the doctor id. |
| POST | `/admin/doctors/{id}/time-off/create` | ADMIN | `TIME_OFF_MANAGE` | Time off is created for the doctor id. |
| POST | `/admin/doctors/{id}/time-off/{timeOffId}/delete` | ADMIN | `TIME_OFF_MANAGE` | Time-off row must belong to the doctor id. |
| POST | `/admin/doctors/create` | ADMIN | `DOCTOR_MANAGE` | — |
| POST | `/admin/doctors/{id}/toggle` | ADMIN | `DOCTOR_MANAGE` | — |
| POST | `/admin/doctors/{id}/delete` | ADMIN | `DOCTOR_MANAGE` | Upcoming appointments prevent deletion. |
| GET | `/admin/medicines` | ADMIN | URL role | — |
| POST | `/admin/medicines/create` | ADMIN | `MEDICINE_MANAGE` | — |
| POST | `/admin/medicines/{id}/delete` | ADMIN | `MEDICINE_MANAGE` | — |
| POST | `/admin/medicines/{id}/stock` | ADMIN | `MEDICINE_MANAGE` | — |
| GET | `/admin/services` | ADMIN | URL role | — |
| GET | `/admin/services/{id}/edit` | ADMIN | `SERVICE_MANAGE` | — |
| POST | `/admin/services/new` | ADMIN | `SERVICE_MANAGE` | — |
| POST | `/admin/services/{id}/edit` | ADMIN | `SERVICE_MANAGE` | — |
| POST | `/admin/services/{id}/price` | ADMIN | `SERVICE_PRICE_EDIT` | — |
| POST | `/admin/services/{id}/toggle` | ADMIN | `SERVICE_MANAGE` | — |
| GET | `/admin/payment-callbacks` | ADMIN | `PAYMENT_AUDIT_VIEW` | Read-only; shows the latest 100 metadata rows. |
| GET | `/doctor/dashboard` | DOCTOR | URL role | — |
| GET | `/doctor/appointments` | DOCTOR | URL role | Results are restricted to the signed-in doctor. |
| GET | `/doctor/appointments/{appointmentId}/record` | DOCTOR | `RECORD_WRITE_ASSIGNED` | `access.canAccessRecord` requires the appointment to belong to the signed-in doctor. |
| POST | `/doctor/appointments/{appointmentId}/record` | DOCTOR | `RECORD_WRITE_ASSIGNED` | `access.canAccessRecord` requires the appointment to belong to the signed-in doctor. |
| GET | `/doctor/records` | DOCTOR | URL role | Records are restricted to the signed-in doctor. |
| GET | `/doctor/profile` | DOCTOR | URL role | Profile is resolved from the authenticated user. |
| POST | `/doctor/profile` | DOCTOR | `PROFILE_EDIT_OWN` | Profile is resolved from the authenticated user. |
| GET | `/patient/assistant` | PATIENT | URL role | — |
| GET | `/patient/dashboard` | PATIENT | URL role | — |
| GET | `/patient/appointments` | PATIENT | URL role | Appointments and offers are restricted to the signed-in patient. |
| GET | `/patient/appointments/book` | PATIENT | URL role | — |
| POST | `/patient/appointments/book` | PATIENT | `APPOINTMENT_BOOK` | Appointment patient id comes from the authenticated user. |
| POST | `/patient/appointments/{id}/cancel` | PATIENT | `APPOINTMENT_CANCEL_OWN` | `access.canCancelAppointment` requires the appointment to belong to the signed-in patient. |
| GET | `/patient/appointments/{id}/reschedule` | PATIENT | `APPOINTMENT_RESCHEDULE_OWN` | `access.canRescheduleAppointment` requires the appointment to belong to the signed-in patient. |
| POST | `/patient/appointments/{id}/reschedule` | PATIENT | `APPOINTMENT_RESCHEDULE_OWN` | `access.canRescheduleAppointment` requires the appointment to belong to the signed-in patient. |
| POST | `/patient/appointments/{id}/reschedule/offers/{offerId}/accept` | PATIENT | `APPOINTMENT_RESCHEDULE_OWN` | `access.canAcceptOffer` verifies that the offer belongs to the patient's appointment. |
| GET | `/patient/records` | PATIENT | URL role | Records are restricted to the signed-in patient. |
| GET | `/patient/notifications` | PATIENT | URL role | Notifications are restricted to the signed-in patient. |
| GET | `/patient/transactions` | PATIENT | URL role | Payment refresh uses `PaymentOrderService` ownership checks. |
| GET | `/patient/prescriptions` | PATIENT | URL role | Prescriptions are restricted to the signed-in patient. |
| POST | `/patient/payments/{orderId}/checkout` | PATIENT | `PAYMENT_OWN` | `access.canPayOrder` and the service require the order to belong to the signed-in patient. |
| POST | `/patient/payments/{orderId}/refresh` | PATIENT | `PAYMENT_OWN` | `access.canPayOrder` and the service require the order to belong to the signed-in patient. |
| GET | `/patient/profile` | PATIENT | URL role | Profile is resolved from the authenticated user. |
| POST | `/patient/profile` | PATIENT | `PROFILE_EDIT_OWN` | Profile is resolved from the authenticated user. |
| POST | `/patient/api/chat` | PATIENT | `ASSISTANT_USE` | Principal user id scopes rate limiting and chat history. |
| GET | `/receptionist/dashboard` | RECEPTIONIST | URL role | — |
| GET | `/receptionist/appointments` | RECEPTIONIST | URL role | — |
| GET | `/receptionist/appointments/doctor/{doctorId}` | RECEPTIONIST | `APPOINTMENT_CANCEL_ANY` | View is scoped to the selected doctor; unknown doctor returns 404. |
| POST | `/receptionist/appointments/{id}/cancel` | RECEPTIONIST | `APPOINTMENT_CANCEL_ANY` | `access.canCancelAppointment` verifies the target exists. |
| GET | `/receptionist/queue` | RECEPTIONIST | URL role | — |
| POST | `/receptionist/queue/{id}/call` | RECEPTIONIST | `QUEUE_MANAGE` | Queue entry is loaded by id. |
| POST | `/receptionist/queue/{id}/done` | RECEPTIONIST | `QUEUE_MANAGE` | Queue entry is loaded by id. |
| GET | `/receptionist/prescriptions` | RECEPTIONIST | URL role | — |
| POST | `/receptionist/prescriptions/{prescriptionId}/invoice` | RECEPTIONIST | `PRESCRIPTION_PROCESS` | Prescription and patient are resolved by the service. |
| POST | `/receptionist/prescriptions/{prescriptionId}/handover` | RECEPTIONIST | `PRESCRIPTION_PROCESS` | Prescription and paid order are resolved by the service. |
| POST | `/receptionist/prescriptions/{prescriptionId}/cash` | RECEPTIONIST | `PRESCRIPTION_PROCESS` | The service locks the unpaid prescription invoice and checks for active online payments before recording cash and handover. |
| GET | `/receptionist/transactions` | RECEPTIONIST | URL role | — |
| POST | `/receptionist/transactions/{orderId}/refund-done` | RECEPTIONIST | `REFUND_PROCESS` | `access.canProcessRefund` requires a pending appointment refund. |
| GET | `/receptionist/profile` | RECEPTIONIST | URL role | Profile is resolved from the authenticated user. |
| POST | `/receptionist/profile` | RECEPTIONIST | `PROFILE_EDIT_OWN` | Profile is resolved from the authenticated user. |

The three id-based read pages for schedules, service editing, and receptionist doctor appointments have explicit method permissions in addition to their URL role rules. The endpoint authorization coverage test checks every application handler. Its allow-list contains only the public endpoints above and named role-gated GET pages; a new unannotated handler fails the test.

## Request flow

```text
URL role rule -> method permission -> ownership policy -> service ownership/business check
```

An absent id returns 404. An existing resource owned by another user is denied with 403. Web denials use the existing 403 page; chat API denials use the generic JSON response shape. Audit logs contain user id, role, method, path, and rule, without email addresses, request bodies, or tokens.
