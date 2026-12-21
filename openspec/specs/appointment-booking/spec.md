# appointment-booking Specification

## Purpose

Creates confirmed service appointments while preserving customer ownership and preventing overlapping use of dealership bays and qualified technicians.

## Requirements

### Requirement: Validate booking ownership and service eligibility
The booking API SHALL verify the selected customer, vehicle ownership, dealership service offering, business hours, interval rules, and technician eligibility before confirming an appointment.

#### Scenario: Book a customer-owned vehicle
- **WHEN** a known customer submits a valid booking for a vehicle they own and a service offered by the selected dealership
- **THEN** the API creates a confirmed appointment associated with that customer, vehicle, service, and dealership

#### Scenario: Book a vehicle owned by another customer
- **WHEN** a customer submits a booking for a vehicle they do not own
- **THEN** the API rejects the request and creates no appointment

### Requirement: Atomically assign a bay and qualified technician
The booking API SHALL confirm an appointment only when one dealership bay and one technician eligible for the selected service are available for the entire interval, and SHALL persist the appointment and both assignments atomically.

#### Scenario: Confirm an available booking
- **WHEN** both required resources remain available at booking time
- **THEN** the API returns a confirmed appointment with one bay and one qualified technician assigned

#### Scenario: Resolve a concurrent resource conflict
- **WHEN** a competing transaction claims the selected pair before the booking commits
- **THEN** the booking retries another eligible pair in the same request, or returns HTTP 409 without a partial appointment when no pair remains

#### Scenario: Prevent overlapping resource assignments
- **WHEN** two requests attempt overlapping appointments using the same bay or the same technician
- **THEN** no overlapping assignments are committed

### Requirement: Treat each booking POST as a separate attempt
The booking API SHALL NOT deduplicate requests or require a request idempotency key.

#### Scenario: Repeat an identical booking request
- **WHEN** a customer submits the same valid booking POST again and another eligible resource pair is available
- **THEN** the API creates a distinct appointment for the second request

### Requirement: Restrict appointment reads to the selected customer
The local appointment list and detail APIs SHALL return only appointments owned by the customer identified by `X-User-Id`.

#### Scenario: Read a customer's own appointments
- **WHEN** a customer requests their appointment list or one of their appointment details
- **THEN** the API returns only records owned by that customer

#### Scenario: Read another customer's appointment
- **WHEN** a customer requests another customer's appointment by ID
- **THEN** the API returns not found without disclosing the other customer's record
