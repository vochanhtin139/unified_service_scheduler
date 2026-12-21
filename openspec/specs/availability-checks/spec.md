# availability-checks Specification

## Purpose

Reports whether a requested service interval appears bookable using the selected dealership's hours, bays, and qualified technicians.

## Requirements

### Requirement: Normalize and validate service intervals
The API SHALL derive fixed-service end times and SHALL validate requested times against the selected service and dealership-local scheduling rules.

#### Scenario: Calculate a listed service interval
- **WHEN** an availability request selects a fixed-duration service and supplies a valid start time
- **THEN** the API calculates the end time from the configured service duration

#### Scenario: Validate a custom service interval
- **WHEN** an availability request selects the custom-service type
- **THEN** the request must include a 3-to-200-character description and an explicit end time

#### Scenario: Reject invalid time boundaries
- **WHEN** a request contains a misaligned time, a non-positive interval, a duration outside 30 to 480 minutes, or an interval crossing the dealership-local day
- **THEN** the API rejects the request with a client error

#### Scenario: Enforce dealership opening hours
- **WHEN** a valid interval falls outside the dealership's opening hours for that local day
- **THEN** availability is reported as false with an outside-business-hours reason

### Requirement: Check eligible resources without reserving them
The API SHALL report availability only when a bay and a technician qualified for the selected service are both free for the full interval, and SHALL NOT reserve resources or create an appointment.

#### Scenario: A qualified resource pair is free
- **WHEN** an availability request is valid and an eligible bay-technician pair has no overlapping booking
- **THEN** the response reports the normalized interval as available and leaves appointment data unchanged

#### Scenario: No eligible resource pair is free
- **WHEN** no dealership bay and service-qualified technician are both free for the full interval
- **THEN** the response reports unavailable with a no-qualified-resource reason and leaves appointment data unchanged

#### Scenario: Availability changes before booking
- **WHEN** another customer books a resource after an availability response was returned
- **THEN** the earlier response does not reserve that resource or guarantee a later booking
