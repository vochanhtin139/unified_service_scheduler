# demo-ui Specification

## Purpose

Lets a developer demonstrate the scheduler's catalogue, availability, booking, and appointment-read flows through a local browser interface.

## Requirements

### Requirement: Guide the user through booking inputs
The demo UI SHALL let a user select a local customer, dealership, owned vehicle, and service, then enter a requested appointment interval.

#### Scenario: Prepare a booking
- **WHEN** a user selects a customer and dealership
- **THEN** the UI displays vehicles for that customer and services offered by that dealership

### Requirement: Use the live service for availability and appointments
The demo UI SHALL use the running scheduler API for availability checks, appointment creation, and appointment reads, and SHALL NOT fabricate appointment records.

#### Scenario: Check availability
- **WHEN** a user submits a valid appointment interval for an availability check
- **THEN** the UI displays the API's advisory result without creating an appointment

#### Scenario: Create and view an appointment
- **WHEN** a user submits a booking or opens their appointment list
- **THEN** the UI displays the appointment result returned by the scheduler API

### Requirement: Communicate booking failures
The demo UI SHALL display API validation and booking-conflict errors without presenting a failed booking as confirmed.

#### Scenario: Booking is rejected
- **WHEN** the API rejects a booking because the input is invalid or no resource pair remains
- **THEN** the UI shows the error and does not display a confirmed appointment for that request
