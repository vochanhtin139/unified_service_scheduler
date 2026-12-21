# Design

## Context

This is a retrospective record of the implementation described in `docs/implementation-plan.md`. The service already runs as a Spring Boot application with PostgreSQL, a local-only reference-data profile, REST APIs, and a browser demo. The proposal explains why the work is being captured in OpenSpec; the delta specs define observable behavior.

## Goals / Non-Goals

**Goals:**

- Preserve the decisions that make local startup repeatable and appointment allocation safe under concurrent requests.
- Explain the data, transaction, migration, and verification choices behind the requirements.
- Make the final schema and local-versus-production boundaries explicit.

**Non-Goals:**

- Change application behavior or introduce implementation work.
- Emulate the excluded cloud infrastructure or production identity provider locally.
- Add cancellation, staff management, or a production technician-certification catalogue.

## Decisions

### Run the service and PostgreSQL through Docker Compose

Use the repository's Dockerfile and `compose.yaml` to build the service and run it alongside PostgreSQL 17. The documented `./run-local.sh` command waits for health checks so the demo starts from a known-ready state. A persistent volume retains local appointments between restarts.

**Alternative considered:** Require developers to install and configure PostgreSQL and Java separately. Compose was chosen to reduce machine-specific setup and make the service reproducible with one command.

### Keep reference fixtures local and appointments real

Use Flyway for versioned schema migrations and a local-profile seed for customers, vehicles, dealerships, service types, resources, eligibility, and business hours. Do not seed appointments; booking records are created only through the API. V901 removes the legacy idempotency column from the final schema without rewriting the historical V1 migration.

**Alternative considered:** Put all sample data in the base schema or seed sample appointments. The local-only seed avoids coupling production setup to demo identities, and leaving appointments empty ensures the demo exercises actual booking behavior.

### Enforce resource conflicts in PostgreSQL

Use separate PostgreSQL GiST exclusion constraints for bay and technician intervals, with half-open `[start, end)` ranges. The application searches for eligible pairs inside a transaction, and on exclusion SQLSTATE `23P01` tries another pair. If no pair remains, it returns HTTP 409. This avoids relying on a check-then-write availability query for correctness and avoids a global slot lock.

**Alternative considered:** Serialize bookings with an application-level dealership or slot lock. Database constraints were chosen as the final authority and allow unrelated resource pairs to be booked concurrently.

### Treat availability as advisory and booking POSTs as distinct

Availability performs a read-only resource check; booking revalidates and atomically assigns resources. Request idempotency and duplicate suppression are intentionally absent, so a repeated valid POST is a separate attempt and can create another appointment when resources remain.

**Alternative considered:** Reserve capacity during availability or deduplicate identical POSTs. Neither behavior matches the agreed workflow: the former would turn a check into a hold, while the latter would add a retry mechanism that is not part of scope.

### Keep local identity and cloud boundaries explicit

The local profile uses `X-User-Id` to select a seeded customer. It is a development identity selector, not production authentication. Route 53, CloudFront, ALB, Cognito, Kong, and OpenTelemetry are intentionally not emulated locally.

**Alternative considered:** Add mock services or production-like identity behavior to the local stack. The local demo needs only a clear customer selector, and pretending it is secure authentication would obscure the production boundary.

### Verify with PostgreSQL at integration boundaries

Use unit tests for interval rules, PostgreSQL Testcontainers for migrations, repository behavior, and database constraints, and HTTP system tests against a random-port application. Concurrency tests exercise both a single-pair dealership and a multi-pair dealership. The current suite passes 16 tests across these layers.

**Alternative considered:** Use an in-memory database for component tests. PostgreSQL-specific exclusion constraints and migration behavior require the real database engine.

## Risks / Trade-offs

- **Local `X-User-Id` is not authentication** → Keep its use limited to the local profile and explicitly document the limitation.
- **Availability can become stale before booking** → Revalidate inside the booking transaction and let PostgreSQL constraints reject races.
- **Database-specific constraints require Docker for integration tests** → Use the Maven Wrapper and document that Docker Desktop is required for Testcontainers.
- **Resetting the Compose volume deletes local appointment data** → Make volume deletion an explicit reset command and warn that it is destructive.
- **Technician qualification data is illustrative** → Store explicit sample eligibility rows; do not imply that a production certification catalogue has been defined.

## Migration Plan

The implementation has already been applied locally. Fresh databases run the versioned schema migrations through V901, then receive local reference data when the local profile is active. Existing databases apply V901 to remove the obsolete idempotency column while preserving appointment rows. No application deployment or database migration is needed for this documentation-only OpenSpec change.
