# Proposal

## Why

The implementation plan records the decisions and work for the Keyloop scheduler, but the project has no OpenSpec specifications or task history. Record the implemented behavior and map every numbered plan task into a reviewed, checkable OpenSpec change so future contributors and coding agents can use the same source of truth.

## What Changes

- Establish baseline requirements for the local runtime, customer catalogue, availability, appointment booking, and demo UI.
- Document the existing technical decisions and verification approach.
- Record each numbered implementation-plan task and mark it complete where supported by the implementation and test evidence.
- Archive the completed OpenSpec change and merge its requirements into the baseline specs.
- Do not change application behavior or add new implementation scope.

## Capabilities

### New Capabilities

- `local-runtime`: Run the service and PostgreSQL locally with seeded reference data and no seeded appointments.
- `customer-catalogue`: Browse dealerships, their services, and the selected local customer's vehicles.
- `availability-checks`: Validate requested service intervals and report advisory resource availability.
- `appointment-booking`: Create and retrieve customer-owned bookings with concurrency-safe bay and technician assignments.
- `demo-ui`: Exercise the real local API through the browser-based booking demonstration.

### Modified Capabilities

None. This project has no existing OpenSpec capability specs.

## Impact

- Adds OpenSpec project configuration, GitHub Copilot workflow skills, baseline specs, and an archived change under `openspec/`.
- Uses the existing implementation plan, README, source, migrations, and tests as evidence.
- Does not modify application source, API behavior, or runtime dependencies.
