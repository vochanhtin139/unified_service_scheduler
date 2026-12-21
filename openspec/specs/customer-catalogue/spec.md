# customer-catalogue Specification

## Purpose

Provides the dealership, service, and customer-owned vehicle data required to prepare a local service booking.

## Requirements

### Requirement: Browse dealership service offerings
The API SHALL list dealerships and SHALL list only the services offered by a requested dealership.

#### Scenario: Read dealership catalogue
- **WHEN** a client requests `GET /api/v1/dealerships`
- **THEN** the API returns the available dealerships

#### Scenario: Read services for a dealership
- **WHEN** a client requests `GET /api/v1/dealerships/{dealershipId}/services`
- **THEN** the API returns the services offered at that dealership

### Requirement: List a local customer's vehicles
The local API SHALL use `X-User-Id` to select a seeded customer and SHALL return only vehicles owned by that customer.

#### Scenario: Read owned vehicles
- **WHEN** a client requests `GET /api/v1/vehicles` with a known customer's `X-User-Id`
- **THEN** the API returns that customer's vehicles and excludes vehicles owned by other customers

#### Scenario: Select an unknown customer
- **WHEN** a client requests `GET /api/v1/vehicles` with an unknown customer ID
- **THEN** the API returns a not-found error

### Requirement: Keep local identity selection development-only
The `X-User-Id` header SHALL be treated only as a local development identity selector and SHALL NOT be represented as production authentication.

#### Scenario: Use local identity selection
- **WHEN** a request uses a route that requires `X-User-Id` in the local profile
- **THEN** the API scopes the operation to the selected seeded customer
