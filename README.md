# Unified Service Scheduler

Backend implementation for the Keyloop Scenario A coding challenge.

## Run locally

Start Docker Desktop, then run one command from this directory:

```sh
./run-local.sh
```

This runs `docker compose up --build --wait`, starts PostgreSQL, waits for both database and API health checks, and returns when the system is ready. The app applies Flyway migrations and local-profile sample data on startup. The seed contains no appointments.

The API listens on `http://localhost:8080`; health is at `http://localhost:8080/actuator/health`. PostgreSQL listens on `localhost:5432`.

Open `http://localhost:8080` for the interactive demo. It loads dealership services and customer vehicles from the API, checks availability, creates real appointments, supports custom-service intervals, and lists customer-scoped appointment details. Switch between Alex Morgan and Jamie Patel to demonstrate ownership boundaries. The seed contains no appointment rows.

Suggested walkthrough:

1. Choose a dealership, vehicle, service and future weekday time; check availability.
2. Confirm the booking to create a real appointment.
3. Open **My appointments** to see the assigned bay, technician, status and customer-scoped details.
4. Switch demo customers to see the other customer's appointment list without exposing the first customer's record.
5. Try a custom service to enter its description and end time. A service/time with no eligible resource reports unavailable; availability checks do not reserve capacity.

Bookings made during the demo persist in the local database. Use the documented `./run-local.sh down --volumes` only if you intentionally want to erase the local database and all demo appointments.

## Local API quick start

The local profile uses these seeded customer IDs:

| Customer | `X-User-Id` |
|---|---|
| Alex Morgan | `10000000-0000-4000-8000-000000000001` |
| Jamie Patel | `10000000-0000-4000-8000-000000000002` |

Use the dealership, service, and vehicle IDs from the catalogue endpoints. A fixed-duration service only needs a start time; its end is computed by the API.

```sh
curl http://localhost:8080/api/v1/dealerships
curl -H 'X-User-Id: 10000000-0000-4000-8000-000000000001' \
  http://localhost:8080/api/v1/vehicles
```

Availability is an advisory `POST /api/v1/availability` request with `dealershipId`, `serviceTypeId`, and ISO-8601 `startsAt`. To create a real appointment, call `POST /api/v1/appointments` with `X-User-Id` and `vehicleId`, `dealershipId`, `serviceTypeId`, and `startsAt`. For a custom service, use the seeded custom-service type and include `customServiceDescription` and `endsAt`. The API returns HTTP 409 if the desired interval loses a booking race. There is no request idempotency or duplicate suppression; each booking POST is a separate attempt.

The routes that use `X-User-Id` are available only in the `local` profile. This header merely selects a seed customer; it is not an authentication mechanism.

Example availability and booking requests for Alex's Toyota at the Central Service Centre (weekday UTC hours):

```sh
curl -X POST http://localhost:8080/api/v1/availability \
  -H 'Content-Type: application/json' \
  -d '{"dealershipId":"20000000-0000-4000-8000-000000000001","serviceTypeId":"30000000-0000-4000-8000-000000000001","startsAt":"2030-01-07T09:00:00Z"}'

curl -X POST http://localhost:8080/api/v1/appointments \
  -H 'Content-Type: application/json' \
  -H 'X-User-Id: 10000000-0000-4000-8000-000000000001' \
  -d '{"vehicleId":"60000000-0000-4000-8000-000000000001","dealershipId":"20000000-0000-4000-8000-000000000001","serviceTypeId":"30000000-0000-4000-8000-000000000001","startsAt":"2030-01-07T09:00:00Z"}'
```

The local database uses development-only credentials and a named volume. Stop the services with `./run-local.sh down`. To intentionally remove all local database data, including appointments created while testing, run `./run-local.sh down --volumes`.

## Scope

The local version does not implement Route 53, CloudFront, ALB, Cognito, Kong, or OpenTelemetry. A seeded customer is selected through a development-only `X-User-Id` header; this is not production authentication. All appointment rows must be created through the API.

## Build and tests

Run the test suite with `./mvnw test`. PostgreSQL-backed component and system tests use Testcontainers and require Docker Desktop to be running. They verify the local fixture starts without appointment rows, create bookings through the API, and exercise ownership, database exclusion constraints, and concurrent requests.

## AI collaboration narrative

After completing each step in the implementation plan, I run an AI-driven agentic workflow to review and validate the change before moving on. The pipeline is executed by AI and runs sequentially: a failure stops the workflow, except that explicitly optional stages may be skipped.

1. **Rebase:** Bring the latest `main` branch into the current branch when needed. This step may be skipped when the current branch was just created from an up-to-date `main`.
2. **Fresh-context code review:** Open new agent sessions without prior conversation context and ask them to review the code independently. Starting fresh helps reduce anchoring on earlier decisions and can surface bugs or concerns missed during implementation.
3. **Manual API testing:** Have an agent derive test scenarios from the code change and exercise the service API with manual requests, checking the responses and resulting behavior.
4. **Automated tests:** Run the unit, component, and system test suites.
5. **OpenSpec documentation:** For larger projects with multiple contributors, have an agent read the code changes and document them in OpenSpec. Specs capture what the team intends to build and help keep contributors and coding agents aligned as the work evolves.
6. **Linting:** Run the code linter and stop if it reports lint errors.
7. **CI (optional):** Trigger the CI pipeline when applicable. This stage passes only when CI succeeds.
8. **Push:** Push the branch to GitHub after the required workflow stages pass.

The developer remains the final reviewer. By the time I review a change, the workflow has filtered out many routine issues, so I can focus on the remaining design and correctness decisions. AI assistance supports that review; it does not replace it.

## Reducing AI cost with AXI and RTK

I also use tools such as [AXI](https://axi.md/) and [RTK](https://github.com/rtk-ai/rtk) to reduce AI usage cost. A significant share of token consumption comes from command-line work: the agent runs commands to inspect, build, and test the project, then reads their output. I use these tools to summarize results and filter out nonessential details, so the agent receives the information needed to complete and verify a task without consuming tokens on verbose or irrelevant output. The goal is to reduce noise, not skip checks: important failures and verification evidence must still be preserved.
