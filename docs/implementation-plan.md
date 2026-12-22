# Backend Implementation and Test Plan

## Goal and current state

Build the Keyloop Scenario A backend as a Java/Spring Boot REST service backed by real PostgreSQL appointments. The local stack must be ready to exercise with one command, while users, vehicles, dealerships, service types, bays, technicians, service qualifications, and opening hours are supplied as sample data.

The local Git repository has been initialized on `main`. The Spring Boot service, PostgreSQL schema and local seed, catalogue/availability/booking APIs, Docker runtime, and unit/component/system tests have been implemented. Spring Boot 4.2.1 and Java 21 are selected. Docker Desktop is running and its CLI is available through the bundled path; Maven is not installed globally, so builds and tests use the wrapper.

The local startup command is:

```sh
./run-local.sh
```

It invokes `docker compose up --build --wait`, waits for PostgreSQL and API health, and returns when the service is ready. Flyway applies the schema and local-only seed. The seed contains **zero appointment rows**; every appointment must be created through the API.

## Progress against plan

- Implemented the local runtime, Flyway schema and reference seed, catalogue and availability endpoints, transactional resource-constrained booking, and customer-scoped appointment reads.
- Added a browser-based local demo UI at `/` covering customer booking, custom service, and appointment details; capacity is checked on confirmation through the booking API, and it uses the real API without fabricating appointments.
- Removed request-level idempotency from the booking API and demo UI. Each booking POST is a separate attempt; a Flyway migration removes the idempotency column from existing databases while preserving appointment rows.
- Added unit, PostgreSQL component, and HTTP system tests. `./mvnw -B test` passes all 16 tests.
- `./run-local.sh config` passes. `./run-local.sh up --build --wait` builds and starts the stack, then returns after both PostgreSQL and the API are healthy.
- Verified the live UI in a browser at desktop and mobile widths, including booking, custom-service intervals, and customer-scoped appointment details. The UI static page is covered by the HTTP system test.
- Verified the live health endpoint, dealership and vehicle catalogue, availability response, and seeded reference data: 2 customers, 2 dealerships, and 4 services. A fresh database starts with 0 appointments; the existing local database had 3 appointments, all preserved when migration V901 was applied.
- The repository is committed locally on `main`; no remote or push is configured.

## Agreed scope and decisions

- **Backend:** Java 21, Spring Boot 4.2.1, Maven, REST/JSON, JDBC, Flyway, PostgreSQL 17.
- **Local platform:** Docker Compose starts PostgreSQL and the Spring Boot container. The multi-stage Dockerfile builds with Maven/JDK 21 and runs on a JRE 21 image.
- **Cloud exclusions:** Do not build or emulate Route 53, CloudFront, Cognito, Kong, or OpenTelemetry locally.
- **Development identity:** Use a seeded customer selected by `X-User-Id` in the local profile only. This is a test identity selector, not authentication or authorization for production.
- **Seed boundary:** Include customers, vehicles, dealerships, services, bays, technicians, technician/service eligibility, and business hours. Do not insert appointment rows in migrations, fixtures, or seed SQL.
- **Persistence:** Use Flyway versioned migrations. Store appointments in PostgreSQL; keep reference-data seeds local-profile-only.
- **Booking correctness:** Use a transaction and PostgreSQL exclusion constraints over `[start, end)` for bay and technician conflicts. Do not use a global dealership/slot lock. If a race causes exclusion SQLSTATE `23P01`, try another eligible resource pair in the same booking attempt; if none remain, return HTTP 409.
- **Request retries:** Do not implement request idempotency or duplicate suppression. Each `POST /api/v1/appointments` call is a separate booking attempt.
- **Service/time rules:** Listed services have fixed duration. Custom services require a description and explicit end time. Validate 30-minute increments, one local business day, dealership hours, dealership offering, and technician eligibility.
- **Availability:** Availability checks report whether resources appear available at query time; they do not reserve a bay or technician. Booking rechecks atomically.
- **Conflict policy:** First confirmed wins. A losing request remains unconfirmed and receives HTTP 409.
- **Local demo UI:** Serve a dependency-free browser interface from Spring Boot at `/`. Use API-provided catalogue and vehicle data, real booking and appointment-read requests, a local customer selector, and customer-scoped appointment details. Check capacity on confirmation instead of a separate availability call. Do not seed appointments.

## Implementation sequence and acceptance checks

### Phase 1 — Repository foundation

**Tasks**

1. Keep the initialized Git repository on `main`; add ignore rules for build output, IDE state, and local environment files.
2. Configure Maven Wrapper and a Java 21 Spring Boot 4.2.1 application.
3. Add a multi-stage Dockerfile and `compose.yaml` with PostgreSQL 17, a persistent local volume, a database health check, and app startup conditioned on database health.
4. Configure the `local` profile and expose Actuator health.
5. Add `run-local.sh` so one command works with Docker Desktop's bundled CLI even when `docker` is not on `PATH`.
6. Document start, stop, data reset, and test commands.

**Acceptance checks**

- `./mvnw -q -DskipTests package` succeeds.
- `./run-local.sh config` validates the Compose configuration.
- `./run-local.sh` pulls PostgreSQL, builds the app image, waits for healthy PostgreSQL and API containers, and reports app health as `UP`.
- No cloud service or external identity provider is needed for startup.

**Commit boundary:** `chore: scaffold backend and local runtime`.

### Phase 2 — Schema and local reference fixtures

**Tasks**

1. Create Flyway migration tables for customers, vehicles, dealerships, service types, dealership offerings, bays, technicians, technician/service eligibility, business hours, and appointments.
2. Enforce ownership and dealership consistency with foreign keys; enforce service eligibility for the assigned technician.
3. Add `btree_gist` and separate GiST exclusion constraints for overlapping bay and technician bookings using half-open intervals.
4. Add duration, interval, and custom-service constraints.
5. Add a local-only Flyway seed with at least two customers, multiple dealerships and resources, fixed-duration services, and a custom-service eligibility category.
6. Do not add any `INSERT INTO appointments` to migrations, fixtures, or local seed data.

**Acceptance checks**

- A clean PostgreSQL database migrates successfully.
- Reference rows exist only when the `local` profile is active.
- The appointment row count is zero immediately after startup.
- An invalid ownership/dealership reference or overlapping resource insert is rejected by PostgreSQL.
- An appointment ending exactly when another starts is accepted.

**Commit boundary:** `feat: add scheduler schema and local seed data`.

### Phase 3 — Catalogue, identity context, and availability

**Tasks**

1. Add `GET /api/v1/dealerships`.
2. Add `GET /api/v1/dealerships/{dealershipId}/services`.
3. Add `GET /api/v1/vehicles`, scoped to the local `X-User-Id`.
4. Add `POST /api/v1/availability` accepting dealership, service, start, optional end, and optional custom description.
5. Resolve fixed service end times on the server; for custom work require a description and explicit interval.
6. Validate the dealership/service offering, local timezone alignment, 30-minute increments, duration bounds, single-day interval, and opening hours.
7. Query for at least one bay/qualified-technician pair with no overlapping appointment; do not write or reserve anything.
8. Return stable response and error shapes for unknown resources, invalid requests, and unavailable slots.

**Acceptance checks**

- Seeded catalogue and customer-owned vehicle data can be read through HTTP.
- A valid initial interval reports available without creating an appointment.
- Repeating an availability check still creates no appointment.
- Wrong-dealership services, unqualified technicians, closed hours, invalid intervals, and out-of-hours times are handled according to the API contract.
- Fixed-duration end times cannot be overridden by a mismatching request.

**Commit boundary:** `feat: add catalogue and availability APIs`.

### Phase 4 — Transactional appointment workflow

**Tasks**

1. Add `POST /api/v1/appointments` with `X-User-Id`, vehicle, dealership, service, and interval.
2. Revalidate customer, vehicle ownership, dealership offering, time rules, business hours, and service eligibility at booking time.
3. Begin a transaction and search for an eligible bay/technician pair with no overlapping appointment.
4. Select an available bay/qualified-technician pair and insert the confirmed appointment in one transaction.
5. If PostgreSQL rejects a concurrent overlap with SQLSTATE `23P01`, try other eligible resource pairs within the same booking attempt; when none remain, return HTTP 409.
6. Add customer-scoped `GET /api/v1/appointments` and `GET /api/v1/appointments/{appointmentId}`.
7. Return explicit validation, not-found, and conflict errors; do not convert unexpected database failures into success-shaped responses.

**Acceptance checks**

- A valid booking creates exactly one confirmed appointment with customer, vehicle, service, dealership, bay, technician, and interval linked.
- Repeating an identical POST creates a separate appointment if another eligible resource pair remains; there is no request deduplication.
- A conflicting booking returns HTTP 409 and creates no partial row.
- A request cannot read another customer's appointment or book another customer's vehicle.
- Concurrent requests cannot create overlapping assignments; the database remains the final authority.

**Commit boundary:** `feat: add concurrency-safe appointment booking`.

### Phase 5 — Verification and handoff

**Tasks**

1. Add pure unit tests for interval normalization and validation.
2. Add Testcontainers component tests against PostgreSQL for migrations, repository queries, constraints, rollback, repeated distinct booking requests, and removal of the legacy idempotency column.
3. Add HTTP system tests using a random port and PostgreSQL; verify startup state and end-to-end booking behavior.
4. Add deterministic concurrency tests for both a dealership with one resource pair and one with multiple resource pairs.
5. Assert both API response shapes/statuses and persisted database rows.
6. Document endpoint contracts, sample customer IDs, example requests, local startup/reset, and test commands.
7. Run the entire Maven test suite, validate Compose, start the stack, exercise the HTTP flow, and inspect the Git diff before final commits.

**Acceptance checks**

- `./mvnw test` passes with Docker Desktop running.
- `./run-local.sh config` passes.
- `./run-local.sh` starts the complete local stack and waits for health to become `UP`.
- The appointment table starts empty; an API request creates the first appointment.
- Concurrent claims for a single resource pair produce one success and one HTTP 409; a multi-pair dealership uses both available pairs before returning 409 for an additional claim.

**Commit boundary:** `test: cover booking rules and local system flow`.

## Test plan and edge-case matrix

Use JUnit 5 and Spring test support. Use PostgreSQL Testcontainers rather than H2 for PostgreSQL-specific behavior. Run fast domain tests independently, then component and system tests with Docker enabled.

| Test group | Setup and action | Required assertion |
|---|---|---|
| Fixed-duration rules | Omit end time for a listed service; then provide the exact end and a mismatched end. | Server computes the configured duration; exact end succeeds; mismatched end returns 400. |
| Custom-service rules | Submit missing/blank/too-long descriptions, missing end, non-30-minute duration, and a valid custom service. | Invalid inputs return 400; valid custom interval is stored with the generic custom qualification category. |
| Interval boundaries | Try equal/reversed times, seconds/nanos, off-grid minutes, an interval over the maximum, and two adjacent intervals. | Invalid intervals are rejected; `[start,end)` adjacency is accepted; overlap is not. |
| Business hours/timezone | Check opening boundary, closing boundary, closed weekday, out-of-hours, UTC offsets, DST/local-day boundary. | Local-time rules are applied using the dealership timezone; cross-local-day work is rejected; no appointment is written on an unavailable check. |
| Ownership and dealership | Use a missing customer, unknown/wrong-owner vehicle, unknown dealership, and service not offered by the selected dealership. | Errors are explicit; no appointment row is created. |
| Technician eligibility | Request a service for which no technician at that dealership is qualified. | Availability is false and booking returns 409; no unqualified technician is assigned. |
| PostgreSQL constraints | Insert overlapping records on the same bay, then same technician; insert a cross-dealership assignment; insert a wrong-owner vehicle. | Each invalid write is rejected by the specific DB constraint/FK; adjacent intervals and different resources remain valid. |
| Transaction rollback | Force an insert to fail after transaction work begins. | No appointment or partial assignment remains committed. |
| Repeated POSTs | Send the same booking request more than once when multiple resource pairs are available. | Each POST creates a distinct appointment; the API does not deduplicate requests. |
| Concurrent booking | Send simultaneous requests at a dealership with one resource pair, then at one with multiple eligible pairs. | A single pair yields one confirmation and one 409; multiple pairs are used before the remaining request gets 409; no resources overlap. |
| API/system flow | Start Compose, inspect health/catalogue/vehicles, check availability, book, retrieve, and list. | Health is `UP`; reference data exists; appointments start empty; only the API creates appointment rows; ownership is enforced. |
| Request errors | Omit/mangle required headers, UUIDs, JSON, timestamps, and required fields. | Consistent 400 JSON error bodies; no stack traces or partial writes are returned. |

Commands:

```sh
./mvnw test
./run-local.sh config
./run-local.sh
```

`./run-local.sh down --volumes` is a destructive local reset: it deletes all persisted local appointments and database state. Use it only when a clean database is intentionally required.

## Local API contract

| Method and route | Purpose | Local identity |
|---|---|---|
| `GET /api/v1/dealerships` | List dealerships | Not required |
| `GET /api/v1/dealerships/{id}/services` | List services offered at a dealership | Not required |
| `GET /api/v1/vehicles` | List current customer's vehicles | `X-User-Id` |
| `POST /api/v1/availability` | Check an interval without reserving it | Not required |
| `POST /api/v1/appointments` | Create a booking | `X-User-Id` |
| `GET /api/v1/appointments` | List current customer's appointments | `X-User-Id` |
| `GET /api/v1/appointments/{id}` | Read an appointment owned by current customer | `X-User-Id` |
| `GET /actuator/health` | Container readiness | Not required |

All booking times use ISO-8601 offset date-times and are stored as instants. The local sample dealerships use UTC opening hours. Seeded user IDs and catalogue/availability/booking API examples are documented in the README.

## Risks and assumptions

- Docker Desktop is installed and the daemon responds, but the CLI is not on the shell `PATH`; `run-local.sh` resolves the bundled macOS CLI. On other platforms, put `docker` on `PATH` or set `DOCKER_CLI`.
- Maven is not installed globally; the Maven Wrapper is included for host-side builds.
- Testcontainers needs a working Docker Desktop daemon for PostgreSQL component and system tests.
- The challenge does not define a technician certification catalogue or production identity provider. Use explicit sample eligibility rows; the local user header must never be treated as production authentication.
- The challenge assumes one shared timezone. Sample hours use UTC, and the implementation must validate the dealership timezone rather than silently treating every input as local machine time.
- There is no appointment cancellation or staff-management scope in the current challenge requirements.
- Availability queries are advisory. Database exclusion constraints, not read-before-write logic, guarantee no overlapping bay or technician bookings.
