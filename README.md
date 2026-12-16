# Clinic

A clinic application built with Spring Boot, Thymeleaf, and MySQL.

## Folder structure

```text
Clinic/
|-- database/                 # Schema, initial data, and SQL migrations
|   `-- migrations/
|-- docs/                     # Design documents, coursework, and examples
|-- scripts/                  # Helper scripts for project work
|-- src/
|   |-- main/
|   |   |-- java/org/example/clinic/
|   |   |   |-- config/       # Spring and security configuration
|   |   |   |-- controller/   # Handles requests and prepares responses
|   |   |   |-- dao/          # Database access and queries
|   |   |   |-- entity/       # Application data/domain representations
|   |   |   |-- factory/      # Object creation using the Factory pattern
|   |   |   |-- observer/     # Change notifications using the Observer pattern
|   |   |   |-- service/      # Business rules and workflows
|   |   |   `-- util/         # General technical utilities
|   |   `-- resources/
|   |       |-- static/       # CSS, JavaScript, and static assets
|   |       |-- templates/    # Thymeleaf pages
|   |       |-- application.yaml
|   |       `-- application-dev.yaml
|   `-- test/                 # Test source files
|-- pom.xml                   # Dependencies and Maven configuration
|-- mvnw, mvnw.cmd            # Maven Wrapper for Linux/macOS and Windows
`-- .env.example              # Example integration configuration without credentials
```

The `target/`, `.idea/`, and `.venv/` folders contain build output or local configuration. They are not primary source folders and do not need to be committed to Git.

## Understanding the application flow

For web pages, the flow usually looks like this:

```text
Browser -> Controller -> Service -> DAO -> Database<- data/response <-
```

- `controller` handles URLs and forms, and selects a page or response.
- `service` applies business rules. For example, it checks an appointment’s status before creating an invoice.
- `dao` performs database operations, such as searching for or saving data.
- `entity` models the data used by the application.
- `resources/templates` contains the views rendered for users.

> If you are unsure where to find a feature, start with the controller that handles its URL, then follow its calls to the service and DAO.

## Running the application

Make sure Java 21 and MySQL are available, then set up the database according to the [setup guide](docs/SETUP.md). The `dev` profile provides default local connection settings for `localhost:3307/clinic`, user `root`, and an empty password. If your local MySQL settings differ, set the connection variables before running the application.

In Windows PowerShell:

```powershell
$env:DB_URL = "jdbc:mysql://localhost:3307/clinic"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = ""
$env:SPRING_PROFILES_ACTIVE = "dev"
.\mvnw.cmd spring-boot:run
```

On macOS or Linux:

```bash
export DB_URL="jdbc:mysql://localhost:3307/clinic"
export DB_USERNAME="root"
export DB_PASSWORD=""
export SPRING_PROFILES_ACTIVE="dev"
./mvnw spring-boot:run
```

For DeepSeek and Midtrans integrations, copy `.env.example` to `.env`, then enter the appropriate values. The local `.env` file is not committed to Git. Restart the application after changing its values.

By default, the application runs at `http://localhost:8081`. Instructions for the AI Assistant, Midtrans Sandbox, and database migrations are in [docs/SETUP.md](docs/SETUP.md).

The role, permission, and resource ownership models are described in [docs/RBAC.md](docs/RBAC.md).

Status appointment, alur pembayaran/refund, efek seat dan queue, serta job reschedule dijelaskan di [docs/APPOINTMENT_LIFECYCLE.md](docs/APPOINTMENT_LIFECYCLE.md).

## Database scripts

- `database/schema.sql` creates the final schema for new installations, including weekly doctor schedules with patient quotas.
- `database/seed.sql` is prepared for initial data.
- For an existing database, run the manual migrations once, in order: `002_commerce.sql`, `003_appointment_slots.sql`, `004_specialist_services.sql`, `005_doctor_schedule_slots.sql`, `006_drop_appointment_slots.sql`, `007_queue_number_guard.sql`, then `008_booking_guards.sql`. See [docs/SETUP.md](docs/SETUP.md) for prerequisites and warnings.

New installations use `schema.sql` and do not run migrations `003` through `008`. Do not rerun migrations that have already been applied. Migration `006` permanently deletes the clinic-wide slots table; back up the database and run the checks listed in the file header before applying it. Before migration `008`, run the duplicate checks in its header and proceed only if they return no rows.

Admins configure doctors’ weekly schedules and patient quotas for each time range. Patients choose a service, then select an available date and time range from active doctors who specialize in that service. Availability is shown for each doctor’s schedule on a specific date and accounts for appointments that have not been cancelled.

## Protecting local configuration

Do not upload API keys, database passwords, or Midtrans credentials to a public repository. For future projects, store secrets in environment variables or in local configuration files excluded from Git.
