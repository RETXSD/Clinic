# Project rules
Spring Boot 3.3.5 / Java 21 / Thymeleaf / Spring Security / Spring JDBC (hand-written DAOs, no JPA) / MySQL.
Request flow: Controller -> Service -> DAO -> Database. Code lives in src/main/java/org/example/clinic/.

- Make minimal, focused diffs. Follow existing patterns, naming and package layout.
- Do not add dependencies unless required; say why in the summary (spring-boot-starter-validation is already present).
- Do not introduce JPA, Flyway or other frameworks.
- Do not edit database/schema.sql or database/migrations/* unless the task says so.
- Do not change the Midtrans signature verification or the webhook behavior (/api/midtrans/notifications).
- Keep all SQL parameterized. Never commit secrets or real API keys.
- UI text stays in English, matching existing templates.
- Run the tests before finishing (Windows: .\mvnw.cmd test, Linux/macOS: ./mvnw test).
- In your final summary list: changed files, tests added, and any bugs you noticed but did NOT fix.