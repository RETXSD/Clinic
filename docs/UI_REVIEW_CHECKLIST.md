# UI Review Checklist

Review each page at **390px**, **768px**, **1024px**, and **1440px** wide. At every width, check that the page itself does not scroll horizontally, tables scroll inside their own containers, long names and emails remain readable, and interactive targets are easy to reach. At 390px, also check one-handed navigation and single-column forms.

## Start the demo application

Use a disposable local demo database. From the repository root, start MySQL on the development default `localhost:3307`, then load the final schema and demo data:

```text
mysql -h localhost -P 3307 -u root
SOURCE database/schema.sql;
SOURCE database/seed.sql;
exit
```

The dev profile defaults to the `clinic` database, MySQL user `root`, and an empty password. If your local MySQL has a different root password, add `-p` to the MySQL command and set `DB_PASSWORD` in the application terminal. Do not use the demo seed in production.

In a second terminal, from the repository root, start Spring Boot with the dev profile.

**Windows PowerShell**

```powershell
$env:SPRING_PROFILES_ACTIVE = "dev"
.\mvnw.cmd spring-boot:run
```

**macOS/Linux bash**

```bash
export SPRING_PROFILES_ACTIVE=dev
./mvnw spring-boot:run
```

Open [http://localhost:8081](http://localhost:8081). The demo accounts from `database/seed.sql` all use the shared password `password`:

| Role | Email |
| --- | --- |
| Admin | `admin@clinic.test` |
| Receptionist | `receptionist@clinic.test` |
| Doctor | `doctor@clinic.test` |
| Patient | `patient@clinic.test` |
| Patient (second account) | `patient2@clinic.test` |

## Page-by-page review

Check every row at all four widths listed above.

| Route / page | Role or account | What to inspect |
| --- | --- | --- |
| `/` | Guest or signed-in user | Redirect/landing behavior and keyboard access to sign-in. |
| `/login` | Guest | Centered card, password show/hide, field errors, focus order, and 44px controls. |
| `/register` | Guest | Form width, field hints/errors, password visibility, and wrapping at 390px. |
| `/admin/dashboard` | Admin | Stat tile stagger, shortcut grid, long dashboard tables, and empty states. |
| `/admin/users` | Admin | User table, add-user dialog, inline actions, and confirmation dialog. |
| `/admin/doctors` | Admin | Doctor rows, schedule/time-off links, no-schedule badge, create dialog, and delete confirmation. |
| `/admin/doctors/{id}/schedules` | Admin | Schedule table, quota edit forms, add form, and delete confirmation. |
| `/admin/doctors/{id}/time-off` | Admin | Date form, time-off list, and destructive confirmation. |
| `/admin/medicines` | Admin | Medicine list, inline stock edits, add dialog, and delete confirmation. |
| `/admin/services` | Admin | Service table, price alignment, create form, and service links. |
| `/admin/services/{id}/edit` | Admin | Single-column form, field hints/errors, and save/cancel actions. |
| `/receptionist/dashboard` | Receptionist | Today queue summary, reschedule/refund counts, follow-up actions, and empty states. |
| `/receptionist/appointments` | Receptionist | Filter toolbar, responsive appointment tables, reschedule offers, and cancel confirmation. |
| `/receptionist/appointments/doctor/{doctorId}` | Receptionist | Doctor/date heading, long patient names, table scrolling, and empty state. |
| `/receptionist/queue` | Receptionist | Current patient highlight, Call/Done loading states, filters, and mobile table cards. |
| `/receptionist/prescriptions` | Receptionist | Medicine directions, invoice and handover actions, and handover confirmation. |
| `/receptionist/transactions` | Receptionist | Amount alignment, refund badges, refund queue, and refund-done confirmation. |
| `/receptionist/profile` | Receptionist | Single-column profile form, long email wrapping, hints, and inline errors. |
| `/doctor/dashboard` | Doctor | Today queue, next-patient highlight, stat tiles, and empty state. |
| `/doctor/appointments` | Doctor | Patient/appointment list, status badges, action labels, and mobile cards. |
| `/doctor/appointments/{appointmentId}/record` | Doctor | Grouped record form, medicine row add/remove, and sticky Save action on small screens. |
| `/doctor/records` | Doctor | Record list, long notes, table/card layout, and empty state. |
| `/doctor/profile` | Doctor | Single-column profile form, long email wrapping, hints, and inline errors. |
| `/patient/dashboard` | Patient | Next appointment, stat row, recent activity, quick actions, and empty state. |
| `/patient/appointments/book` | Patient | Service picker, availability table scrolling, selected/full slot states, and notes form. |
| `/patient/appointments` | Patient | Upcoming, needs-action, and history sections; offers; cancel/reschedule actions and dialogs. |
| `/patient/appointments/{id}/reschedule` | Patient | Shared slot table, offer details, empty state, and action layout. |
| `/patient/records` | Patient | Record cards, long clinical notes, heading order, and empty state. |
| `/patient/prescriptions` | Patient | Medicine directions, payment/refund badges, and responsive table cards. |
| `/patient/transactions` | Patient | Payment and refund states, numeric alignment, and responsive transaction history. |
| `/patient/notifications` | Patient | Unread emphasis, read controls, labels, and empty state. |
| `/patient/profile` | Patient | Single-column form, password fields, long email wrapping, and inline errors. |
| `/patient/assistant` | Patient | Chat scrolling, live announcements, emergency notice, booking link, privacy text, and composer fit. |
| `/error/403` and HTTP 403 | Any role | Friendly error layout, focusable return link, and no exception details. |
| HTTP 400, 404, and 500 responses | Any role | Shared error layout, no horizontal overflow, and no exception message or stack trace. |

## Keyboard and assistive-technology pass

- Tab through the skip link, navigation, page controls, and dialogs; confirm focus is always visible and follows reading order.
- Open and close the mobile navigation with the keyboard; verify closed links are skipped and Escape closes open menus.
- Open a confirmation dialog, tab in both directions, press Escape, and confirm focus returns to the initiating control. Repeat with the custom doctor form dialogs.
- Check alerts and chat updates are announced; verify status meaning is conveyed by visible text as well as color.
- Zoom the browser text and confirm labels, long names, and forms remain usable.
