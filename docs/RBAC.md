# Role-based access control

The application uses three authorization layers. The URL role rules remain the first gate, method permissions authorize individual actions, and ownership policies narrow access to a specific appointment or payment order. Services keep their own ownership checks as a final safeguard.

## Roles and permissions

Authorities are built in code from the user's `Role`: each principal keeps `ROLE_<ROLE>` and receives the corresponding `PERM_<NAME>` authorities. There are no role or permission tables in the database.

| Role | Permissions |
| --- | --- |
| ADMIN | `USER_MANAGE`, `DOCTOR_MANAGE`, `SCHEDULE_MANAGE`, `TIME_OFF_MANAGE`, `MEDICINE_MANAGE`, `SERVICE_MANAGE`, `SERVICE_PRICE_EDIT`, `PROFILE_EDIT_OWN` |
| RECEPTIONIST | `APPOINTMENT_CANCEL_ANY`, `QUEUE_MANAGE`, `PRESCRIPTION_PROCESS`, `TRANSACTION_VIEW`, `REFUND_PROCESS`, `PROFILE_EDIT_OWN` |
| DOCTOR | `RECORD_WRITE_ASSIGNED`, `PROFILE_EDIT_OWN` |
| PATIENT | `APPOINTMENT_BOOK`, `APPOINTMENT_CANCEL_OWN`, `APPOINTMENT_RESCHEDULE_OWN`, `TRANSACTION_VIEW`, `PAYMENT_OWN`, `ASSISTANT_USE`, `PROFILE_EDIT_OWN` |

This is an explicit least-privilege map. Administration permissions belong only to ADMIN; receptionists have no administration permissions. ADMIN has no clinical permissions such as queue management, prescription processing, appointment cancellation, or record writing. Patient and doctor actions that concern an individual resource are additionally limited by ownership policies.

## Action and ownership matrix

| Endpoint | Required permission | Additional policy |
| --- | --- | --- |
| `POST /admin/users/create`, `POST /admin/users/{id}/delete` | `USER_MANAGE` | — |
| `POST /admin/doctors/create`, `POST /admin/doctors/{id}/toggle`, `POST /admin/doctors/{id}/delete` | `DOCTOR_MANAGE` | — |
| `POST /admin/doctors/{id}/schedules/create`, `POST /admin/doctors/{id}/schedules/{scheduleId}/quota`, `POST /admin/doctors/{id}/schedules/{scheduleId}/delete` | `SCHEDULE_MANAGE` | — |
| `GET /admin/doctors/{id}/time-off`, `POST /admin/doctors/{id}/time-off/create`, `POST /admin/doctors/{id}/time-off/{timeOffId}/delete` | `TIME_OFF_MANAGE` | — |
| `POST /admin/medicines/create`, `POST /admin/medicines/{id}/delete`, `POST /admin/medicines/{id}/stock` | `MEDICINE_MANAGE` | — |
| `POST /admin/services/new`, `POST /admin/services/{id}/edit`, `POST /admin/services/{id}/toggle` | `SERVICE_MANAGE` | — |
| `POST /admin/services/{id}/price` | `SERVICE_PRICE_EDIT` | — |
| `POST /receptionist/appointments/{id}/cancel` | `APPOINTMENT_CANCEL_ANY` | Receptionist may cancel any appointment. |
| `POST /receptionist/transactions/{orderId}/refund-done` | `REFUND_PROCESS` | Appointment order; the service allows only a requested refund. |
| `POST /receptionist/queue/{id}/call`, `POST /receptionist/queue/{id}/done` | `QUEUE_MANAGE` | — |
| `POST /receptionist/prescriptions/{id}/invoice`, `POST /receptionist/prescriptions/{id}/handover` | `PRESCRIPTION_PROCESS` | — |
| `GET` and `POST /doctor/appointments/{appointmentId}/record` | `RECORD_WRITE_ASSIGNED` | Appointment must belong to the signed-in doctor's doctor record. |
| `POST /patient/appointments/book` | `APPOINTMENT_BOOK` | — |
| `POST /patient/appointments/{id}/cancel` | `APPOINTMENT_CANCEL_OWN` | Appointment must belong to the signed-in patient. |
| `GET /patient/appointments/{id}/reschedule` | `APPOINTMENT_RESCHEDULE_OWN` | Appointment must belong to the signed-in patient. |
| `POST /patient/appointments/{id}/reschedule` | `APPOINTMENT_RESCHEDULE_OWN` | Appointment must belong to the signed-in patient. |
| `POST /patient/appointments/{id}/reschedule/offers/{offerId}/accept` | `APPOINTMENT_RESCHEDULE_OWN` | Offer must belong to an appointment of the signed-in patient. |
| `POST /patient/payments/{orderId}/checkout`, `POST /patient/payments/{orderId}/refresh` | `PAYMENT_OWN` | Payment order must belong to the signed-in patient. |
| `POST /patient/api/chat` | `ASSISTANT_USE` | — |
| `POST /receptionist/profile`, `POST /doctor/profile`, `POST /patient/profile` | `PROFILE_EDIT_OWN` | Profile is resolved from the authenticated user. |

The existing role URL rules are retained: `/admin/**`, `/receptionist/**`, `/doctor/**`, and `/patient/**` are restricted to their matching role. Dashboard and other read-only pages use that URL gate. `TRANSACTION_VIEW` is assigned to patients and receptionists; their transaction pages are also protected by the matching URL role rule.

`PROFILE_EDIT_OWN` is also present in the ADMIN permission set, but there is currently no admin profile route in the application.

## Ownership and not-found behavior

- Patients can cancel only their own appointments and use only their own payment orders.
- Receptionists may cancel any appointment under `APPOINTMENT_CANCEL_ANY`.
- Doctors can open or save a record only for appointments assigned to their doctor record.
- An absent resource passes the ownership policy so the endpoint/service lookup can return 404. An existing resource owned by another user is denied with 403.
- Payment and medical-record services retain their ownership checks in addition to the controller method policy.

URL denials and method/policy denials each produce one WARN audit line containing user id, role, HTTP method, path, and the matched rule. The audit line excludes email addresses, request bodies, and tokens. Web requests render the existing 403 page; chat API denials return a generic 403 JSON response with the same `reply` field used by chat responses. Unknown IDs continue to render the 404 page.

## Request flow

```text
URL role rule -> method permission -> ownership policy -> service ownership/business check
```

All four layers are useful: URL rules provide a broad first gate, method permissions state which role can perform each action, ownership policies bind actions to the target resource, and service checks protect business operations reached through other call paths.
