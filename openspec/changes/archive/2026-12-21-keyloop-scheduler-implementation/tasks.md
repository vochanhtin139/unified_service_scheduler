# Tasks

This is a retrospective checklist for the completed work in `docs/implementation-plan.md`. The checkboxes record implementation and verification already performed; this OpenSpec change does not add application code.

## Phase 1 — Repository foundation

- [x] 1. Keep the initialized Git repository on `main`; add ignore rules for build output, IDE state, and local environment files.
- [x] 2. Configure Maven Wrapper and a Java 21 Spring Boot 4.2.1 application.
- [x] 3. Add a multi-stage Dockerfile and `compose.yaml` with PostgreSQL 17, a persistent local volume, a database health check, and app startup conditioned on database health.
- [x] 4. Configure the `local` profile and expose Actuator health.
- [x] 5. Add `run-local.sh` so one command works with Docker Desktop's bundled CLI even when `docker` is not on `PATH`.
- [x] 6. Document start, stop, data reset, and test commands.

## Phase 2 — Schema and local reference fixtures

- [x] 1. Create Flyway migration tables for customers, vehicles, dealerships, service types, dealership offerings, bays, technicians, technician/service eligibility, business hours, and appointments.
- [x] 2. Enforce ownership and dealership consistency with foreign keys; enforce service eligibility for the assigned technician.
- [x] 3. Add `btree_gist` and separate GiST exclusion constraints for overlapping bay and technician bookings using half-open intervals.
- [x] 4. Add duration, interval, and custom-service constraints.
- [x] 5. Add a local-only Flyway seed with at least two customers, multiple dealerships and resources, fixed-duration services, and a custom-service eligibility category.
- [x] 6. Do not add any `INSERT INTO appointments` to migrations, fixtures, or local seed data.

## Phase 3 — Catalogue, identity context, and availability

- [x] 1. Add `GET /api/v1/dealerships`.
- [x] 2. Add `GET /api/v1/dealerships/{dealershipId}/services`.
- [x] 3. Add `GET /api/v1/vehicles`, scoped to the local `X-User-Id`.
- [x] 4. Add `POST /api/v1/availability` accepting dealership, service, start, optional end, and optional custom description.
- [x] 5. Resolve fixed service end times on the server; for custom work require a description and explicit interval.
- [x] 6. Validate the dealership/service offering, local timezone alignment, 30-minute increments, duration bounds, single-day interval, and opening hours.
- [x] 7. Query for at least one bay/qualified-technician pair with no overlapping appointment; do not write or reserve anything.
- [x] 8. Return stable response and error shapes for unknown resources, invalid requests, and unavailable slots.

## Phase 4 — Transactional appointment workflow

- [x] 1. Add `POST /api/v1/appointments` with `X-User-Id`, vehicle, dealership, service, and interval.
- [x] 2. Revalidate customer, vehicle ownership, dealership offering, time rules, business hours, and service eligibility at booking time.
- [x] 3. Begin a transaction and search for an eligible bay/technician pair with no overlapping appointment.
- [x] 4. Select an available bay/qualified-technician pair and insert the confirmed appointment in one transaction.
- [x] 5. If PostgreSQL rejects a concurrent overlap with SQLSTATE `23P01`, try other eligible resource pairs within the same booking attempt; when none remain, return HTTP 409.
- [x] 6. Add customer-scoped `GET /api/v1/appointments` and `GET /api/v1/appointments/{appointmentId}`.
- [x] 7. Return explicit validation, not-found, and conflict errors; do not convert unexpected database failures into success-shaped responses.

## Phase 5 — Verification and handoff

- [x] 1. Add pure unit tests for interval normalization and validation.
- [x] 2. Add Testcontainers component tests against PostgreSQL for migrations, repository queries, constraints, rollback, repeated distinct booking requests, and removal of the legacy idempotency column.
- [x] 3. Add HTTP system tests using a random port and PostgreSQL; verify startup state and end-to-end booking behavior.
- [x] 4. Add deterministic concurrency tests for both a dealership with one resource pair and one with multiple resource pairs.
- [x] 5. Assert both API response shapes/statuses and persisted database rows.
- [x] 6. Document endpoint contracts, sample customer IDs, example requests, local startup/reset, and test commands.
- [x] 7. Run the entire Maven test suite, validate Compose, start the stack, exercise the HTTP flow, and inspect the Git diff before final commits.

## Verification evidence

- `./mvnw -B test` passed all 16 tests across unit, PostgreSQL component, and HTTP system test layers.
- `./run-local.sh config` validated the Compose configuration.
- `./run-local.sh up --build --wait` built and started the local stack and waited for PostgreSQL and API health.
- The HTTP system tests verified a fresh seeded database starts with no appointments, creates appointments through the API, enforces ownership, and exercises concurrent single-pair and multi-pair booking outcomes.
- The live local demo and API flow were exercised; the UI was checked at desktop and mobile widths.
- Flyway V901 was applied to the existing local database; its three appointment rows were preserved. Fresh databases end with the V901 schema and local seed, with no appointment rows.

The implementation-plan test matrix is a coverage guide; these results do not imply that every listed input variation has its own dedicated test method.
