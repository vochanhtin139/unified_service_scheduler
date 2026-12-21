# local-runtime Specification

## Purpose

Provides a repeatable local environment for exercising the scheduler with PostgreSQL and development-only reference data.

## Requirements

### Requirement: One-command local startup
The local environment SHALL start PostgreSQL and the scheduler service from the repository's documented startup command and SHALL wait until both services are healthy before reporting readiness.

#### Scenario: Local stack becomes ready
- **WHEN** a developer runs `./run-local.sh`
- **THEN** Docker Compose starts PostgreSQL and the scheduler and the command returns only after the database and application health checks pass

### Requirement: Fresh local database contains reference data only
The local profile SHALL apply the schema and sample reference data without creating appointment rows.

#### Scenario: Start with a fresh local database
- **WHEN** the local stack starts against an empty PostgreSQL volume
- **THEN** customers, vehicles, dealerships, services, resources, eligibility, and business hours are available and the appointments table is empty

#### Scenario: Create local appointment data
- **WHEN** a demo user creates an appointment
- **THEN** the appointment is persisted through the booking API rather than a migration or seed script
