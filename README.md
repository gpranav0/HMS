# Hospital Management System

HMS runs a Spring Boot 4 web application, an [Electron desktop app](standalone/README.md), an interactive Java console, and PostgreSQL 17. All three interfaces use the same service rules and staff accounts when connected to the same HMS deployment. Docker Compose builds and runs the server and database.

## Try HMS

- [Open the hosted web app](https://hms-hospital-management.onrender.com/) and sign in with your staff account.
- [Download the desktop app](https://github.com/gpranav0/HMS/releases/latest) for Windows x64, macOS on Apple silicon or Intel, or Linux on x64 or ARM64. Extract the archive and follow the [desktop guide](standalone/README.md).
- Use the Docker setup below if you want to operate your own HMS instance.

HMS supports multiple hospitals. Each hospital manages its staff accounts, patient records, doctor directory, appointments, waiting queue, pharmacy inventory, and billing. Platform and hospital administrators can review audit history within their scope.

## Start with Docker

1. Start a Docker Engine with Docker Compose available. From this repository, copy the example settings with `cp .env.example .env` in Bash or `Copy-Item .env.example .env` in PowerShell.
2. Set unique values for `HMS_DB_PASSWORD` and `HMS_SUPER_PASSWORD` in `.env`. The first super-user password must contain at least 12 characters and at most 72 UTF-8 bytes. Set `HMS_SUPER_EMAIL` to your sign-in email. The local default is `superadmin@hms.local`.
3. Run `docker compose up --build -d --wait`.
4. Open [HMS](http://localhost:8080) and sign in. Create a hospital in **Hospitals**, select it from the hospital menu, then create its hospital administrator in **Staff accounts**. The hospital administrator signs in with their email and creates reception, doctor, pharmacy, and billing accounts for their hospital.
5. Run `docker compose run --rm console` from an interactive terminal to open the console. Use the same credentials.

On Windows with a Docker engine inside Ubuntu/WSL, run the same Docker commands from Ubuntu. The project directory is `/mnt/c/Users/Dell/Documents/y1/HMS` on this machine.

The Compose stack binds the website to loopback and keeps PostgreSQL on its private network. Use `docker compose logs web` for startup diagnostics and `docker compose down` to stop the stack while retaining PostgreSQL data. The `hms-data` named volume holds the database and Flyway applies migrations during startup. The bootstrap email and password apply only when the first super-user account is created.

## Roles

| Role | Access |
| --- | --- |
| Super admin | All hospitals, hospital administrator provisioning and staff activation, cross-hospital record counts and audit history, and each hospital's operational records |
| Hospital admin | Hospital profile, staff provisioning, activation, and audit history for the assigned hospital, and operational management |
| Reception | Patient registration, doctor directory, appointment scheduling and cancellation, and waiting queue |
| Doctor | Patient and doctor directory, appointment completion, and serving patients in the queue |
| Pharmacy | Medicine inventory and unit prices |
| Billing | Patient directory, bill generation, and recording payment or voiding unpaid bills |

Create patient and doctor records before scheduling an appointment. Use the IDs shown in those lists when linking appointments. Appointments use the hospital’s local wall-clock time. Emergency entries appear before normal entries in the active queue.

## Upgrading existing accounts

The existing `superadmin` account signs in as `superadmin@hms.local` with its existing password. Existing email-shaped identifiers outside the reserved `hms.local` domain are retained. Other legacy identifiers become `account-<id>@hms.local` and are visible in **Staff accounts**. Email sign-in does not send email or verify mailbox ownership.

## Project layout

- `src/main/java/hms/` contains the Spring Boot application, security, shared service, web controller, and interactive console.
- `src/main/resources/templates/` and `static/` contain the browser UI.
- `src/main/resources/db/migration/` contains the PostgreSQL schema migrations.
- `legacy/console/` contains the original Java console and its text data. Run that version from its own directory if needed. The Docker application uses PostgreSQL and does not automatically import that data.

The Dockerfile, Compose configuration, and Maven build file are at the repository root.

## Deployment

Deploy the root `Dockerfile` as a Render Docker web service. Set `HMS_BIND_ADDRESS=0.0.0.0` and `HMS_SECURE_COOKIE=true`. The app listens on Render's `PORT` and reports health at `/actuator/health`.

Set `HMS_DB_URL` to the Neon direct JDBC URL (`jdbc:postgresql://<host>/<database>?sslmode=require`) and configure `HMS_DB_USER` and `HMS_DB_PASSWORD` in Render. Flyway applies the schema on startup. Set `HMS_SUPER_EMAIL` and `HMS_SUPER_PASSWORD` for the first super-admin account.
