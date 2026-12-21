# Unified Service Scheduler — Part 1: System Design

**Assessment:** Keyloop Technical Assessment  
**Scenario:** A — Unified Service Scheduler

## Executive summary

The Unified Service Scheduler lets a customer request an appointment for a vehicle, service, dealership, and time. A booking is confirmed only when one service bay and one technician qualified for that service are both available for the full interval. The design uses a Java/Spring Boot REST service and Aurora PostgreSQL as the authoritative booking system; the database enforces resource-time exclusivity so concurrent requests cannot overbook.

The production target is AWS: CloudFront/WAF and a public load balancer lead to Kong outside EKS, which routes through a private load balancer to stateless scheduler pods. OpenTelemetry and OpenSearch provide correlated logs, metrics, traces, dashboards, and dashboard-only alerts. For the coding challenge, the production topology is a target design; local development can use containers and sample data without an EKS cluster.

## 1. Our understanding of the requirements

Scenario A is about replacing manual service appointment booking. A customer requests a service for a specific vehicle, at a selected dealership and desired time. Before confirming, the business checks that both a service bay and a technician are free for the entire appointment. When both are available, the appointment is confirmed and records the customer, vehicle, service, dealership, bay, technician, and time. The business must not confirm an appointment when the required resources are unavailable.

### Customers and vehicles

- A customer must sign in to book an appointment.
- A visitor who is not signed in may look at available times.
- A customer may have multiple vehicles; each vehicle belongs to one customer.
- A vehicle is identified by its registration/plate number and make/model.
- Customers can choose a make/model from the available list when adding a vehicle. If their model is not listed, they can manually add their car by entering its make, model, and registration/plate number.

### Dealerships and resources

- A dealership has multiple service bays and technicians.
- Each bay and each technician belongs to one dealership.
- A bay and a technician are separate resources; technicians are not permanently assigned to a specific bay.
- The challenge requires a technician qualified for the requested service. Because it does not define a qualification catalogue, the design models technician-to-service eligibility explicitly and uses sample eligibility data. A technician is considered only when qualified for the selected service.
- A booking at one dealership must use that dealership's own bay and technician.

### Services and time

- A listed service type has a fixed duration. The chosen start time and fixed duration determine the appointment end time.
- If the customer's requested service type is not listed, they can enter its description and choose estimated start and end times.
- Start and end times use 30-minute increments, and appointment durations must be multiples of 30 minutes.
- For example, 10:30–12:00 is valid; 10:35–11:30 is not.

### Checking availability

- Both a bay and a technician must be available for the full appointment, not just at its start.
- A booking conflicts with another booking when their time periods overlap. Back-to-back appointments are allowed; one appointment can end at 12:00 and another begin at 12:00.
- Looking at an available time does not reserve it. Availability may change before the customer completes the booking.
- A confirmed appointment uses one bay and one technician for its full duration.

## 2. Use-case diagram

The diagram shows the customer-facing actions in this draft. Visitors can view available times. Customers can sign in, manage their own vehicles, book a service appointment, and view their appointments. Booking requires the customer to be signed in.

![Use-case diagram for the Unified Service Scheduler](diagrams/use-case.svg)

## 3. Two customers request the last available bay and technician

The business should not confirm both requests when only one bay and one technician are available. We considered three ways to decide what happens:

1. **Hold the time for 15 minutes.** The first customer temporarily reserves the bay and technician while completing the booking. If they do not finish in time, the reservation is released. This gives the customer time to sign in, but can leave useful capacity unavailable when someone abandons the booking.
2. **First confirmed wins — chosen for the initial version.** The first customer whose booking is confirmed gets the bay and technician. The other customer is told the time is no longer available and can choose another time or ask to be notified if it opens up. Simply viewing or selecting the time does not reserve it.
3. **Put customers in a queue.** Customers receive a place in line and take turns selecting the time. This gives an explicit order, but makes every customer wait. A waitlist for a time that has already filled is a simpler way to contact customers if capacity becomes available.

### Why choose first confirmed wins?

The booking process described so far does not include payment or another lengthy step after a customer chooses a time. Confirming the first completed booking avoids holding scarce bay and technician capacity for someone who may not finish. It is also easy to explain to customers: a time is theirs once their appointment is confirmed, not merely because they viewed or selected it.

If another customer's booking is confirmed first, the business should not overbook. It should tell the second customer the time has just filled and offer alternatives at the same dealership. A different dealership or a waitlist can be offered as an option, but not selected on the customer's behalf.

If customers often lose a time while signing in or completing the booking, the business can reconsider a short hold based on that experience.

### Customer booking journey

1. The customer or visitor selects a dealership, vehicle, service, and desired time.
2. The business shows times that appear to be available.
3. If the person is not signed in, they sign in before requesting the appointment.
4. The business checks availability again when the customer submits the booking.
5. If a bay and technician are still free for the full time, the business confirms the appointment.
6. If the time has just been taken, the business explains this and offers other times rather than confirming an unavailable booking.

## 4. Challenge assumptions

- If a customer's car model is not listed, they can still add their car by entering its make, model, and registration/plate number.
- Listed service types have fixed durations. For an unlisted service type, the customer enters the service description and selects estimated start/end times.
- For this challenge, all dealerships and customers use one shared timezone. Production timestamps are stored in UTC and displayed in the dealership's configured timezone.
- Qualification rules are represented as technician-to-service eligibility data. The challenge provides no certification levels or rules, so the sample dataset defines which technicians can perform each listed service.
- For an unlisted service, sample data uses a generic custom-service eligibility category; without an eligible technician, the appointment cannot be confirmed.
- Use mock/sample dealerships, bays, technicians, and listed service types for the challenge. A staff-management experience is not required.

## 5. Production architecture

The production target is AWS, with Amazon EKS running the application across multiple Availability Zones. Local development and challenge testing will run on a developer machine using local containers and sample data; developers will not need an EKS cluster to run the application.

![Production architecture and technology diagram for the Unified Service Scheduler](diagrams/production-architecture.svg)

**Route 53 is DNS, not a proxy.** When a customer opens the service's domain, Route 53 resolves it to the CloudFront distribution address. API requests flow from CloudFront/WAF through a public ALB to Kong Gateway, then through a private NLB to the scheduler pods in EKS. Application traffic does not pass through Route 53.

### Component responsibilities

| Component | Role in this design |
|---|---|---|
| Web application | Lets visitors view availability and signed-in customers manage vehicles and appointments. |
| Route 53 | Resolves the application domain to CloudFront; it does not proxy application requests. |
| CloudFront, AWS WAF, and Shield Standard | Serves static content, forwards API traffic, and provides edge protection. WAF rules filter common unwanted web traffic. |
| Public Application Load Balancer (ALB) | Receives HTTPS traffic from CloudFront and forwards it to Kong. |
| Kong API Gateway, outside EKS | Applies gateway policies, routes requests to the scheduler, and creates the authoritative correlation ID. |
| Private Network Load Balancer (NLB) | Provides Kong a private upstream endpoint for the EKS service without exposing scheduler pods publicly. |
| Amazon EKS | Runs stateless Spring Boot pods across three Availability Zones; readiness checks and horizontal autoscaling support availability and changing load. |
| Scheduler Service | Implements customer, vehicle, dealership, service catalogue, availability, and booking rules as a modular monolith. |
| Amazon Cognito | Handles customer sign-in with OpenID Connect; the service validates the access token and authorizes access to customer-owned resources. |
| Aurora PostgreSQL-Compatible | Authoritative store for customers, vehicles, dealerships, bays, technicians, service eligibility, service types, and appointments. Multi-AZ failover supports availability. |
| OpenTelemetry Collector and Amazon OpenSearch Service | Receive and store searchable logs, metrics, and traces; OpenSearch Dashboards visualizes service health and hosts alert monitors. |
| AWS Secrets Manager and AWS KMS | Protect service credentials and encryption keys. |

### Request and booking data flow

1. A visitor opens the web application. Route 53 resolves the domain to CloudFront; CloudFront serves the web assets. When the client requests data, HTTPS traffic passes through WAF and the public ALB to Kong.
2. A visitor may request dealership/service availability without signing in. The scheduler checks catalogue, service duration, dealership-local resources, technician qualification, and existing appointment intervals, then returns times that appear available. This is an advisory result, not a reservation.
3. To book, the customer signs in through Cognito. The client sends the access token and a booking request containing the selected vehicle, dealership, service (or custom description), and interval to `POST /api/v1/appointments`. It includes an idempotency key so a safe retry can return the original result.
4. Kong removes any client-supplied `X-Correlation-ID`, generates a UUID v4, forwards it with the request, and returns it in the response. Kong routes the request over the private NLB to a scheduler pod.
5. The scheduler validates the token, confirms that the vehicle belongs to the customer, validates the requested interval and service, and opens a database transaction against the Aurora writer. It considers only bays at the selected dealership and technicians eligible for the selected service.
6. The service attempts to assign both resources for the complete interval and inserts the appointment. PostgreSQL exclusion constraints reject overlapping use of either resource, including when concurrent requests race. The transaction commits the appointment and both assignments together.
7. On success, the API returns the confirmed appointment. If no eligible bay/technician pair remains, it returns a conflict (HTTP 409) with the request unconfirmed; the client can choose an alternative. A retry with the same idempotency key does not create a duplicate.
8. Kong and the service emit structured telemetry. OpenTelemetry carries trace context and exports telemetry through the Collector to OpenSearch for search, dashboards, and alert monitors.

### Technology choices and rationale

| Area | Choice | Why it fits this system |
|---|---|---|
| Backend | Java with Spring Boot; modular monolith | Booking is a transaction-heavy business workflow where validation, authorization, maintainable domain boundaries, and reliable database integration matter more than minimizing runtime size. Java's static types and Spring's mature transaction, security, validation, testing, and observability integrations help make those rules explicit and reviewable. A modular monolith keeps customer/vehicle, catalogue, availability, and booking modules cohesive without premature network boundaries. Node.js with Express, Python frameworks, and Go can all implement this system; they do not remove the need for database-enforced concurrency correctness. Spring is selected for its mature end-to-end enterprise integration and long-lived service maintainability, not because other languages cannot meet the requirements. |
| API | REST over HTTPS, JSON, documented with OpenAPI | Fits a browser-based booking flow and resource-oriented operations, is broadly interoperable, and provides a stable contract for a frontend or test harness. OpenAPI makes request/response shapes and error cases reviewable and supports contract testing. GraphQL or gRPC would add complexity without a current need for flexible client queries or service-to-service streaming. |
| Database | Aurora PostgreSQL-Compatible, Multi-AZ | The data is relational and requires atomic creation of an appointment with both resource assignments. PostgreSQL transactions, foreign keys, checks, range types, and exclusion constraints can enforce “no overlapping appointment per bay or technician” at the system-of-record boundary. This is a stronger fit for correctness than relying on application-only checks or an eventually consistent store. |
| Runtime | Amazon EKS, three Availability Zones, managed nodes, HPA | Provides a production container platform and independent horizontal scaling for stateless pods. It is an operationally heavier choice than a single VM or managed application runtime, so the challenge itself should run locally with containers; EKS is the stated production target, not a local-development prerequisite. |
| Edge and gateway | Route 53, CloudFront, WAF, public ALB, Kong outside EKS, private NLB | Separates DNS, edge protection, public entry, gateway policy, and private application routing. Keeping Kong outside EKS allows it to be operated and scaled independently of scheduler deployments; the trade-off is an extra network hop and separate gateway capacity to operate. |
| Identity | Amazon Cognito with OpenID Connect | Provides managed customer authentication and standard tokens. The application still performs authorization checks, including vehicle ownership; authentication alone is not authorization. |
| Observability | OpenTelemetry and Amazon OpenSearch Service/Dashboards | Uses vendor-neutral instrumentation and trace context while keeping the agreed search, visualization, and alerting workflow in OpenSearch. No Grafana or email alert channel is part of this design. |
| Secrets and encryption | AWS Secrets Manager and AWS KMS | Keeps credentials out of application images/configuration and provides managed key and secret lifecycle controls. |

#### Why PostgreSQL constraints are central

An application-side “check, then insert” is not sufficient: two requests can both see the same resources as free before either commits. Store appointments as half-open intervals `[start, end)` so adjacent bookings are permitted. Enforce separate exclusion constraints for active appointments on `bay_id` and `technician_id`, using PostgreSQL range overlap and `btree_gist` where required. Validate that start/end times follow the 30-minute rule, and use foreign keys and service-eligibility records to keep assignments inside the selected dealership and qualification rules. The database is the final authority; availability reads never reserve capacity.

### Observability strategy

- Instrument Kong and the Java service with OpenTelemetry. Export structured logs, metrics, and traces through the OpenTelemetry Collector to Amazon OpenSearch Service. OpenTelemetry provides instrumentation and transport; OpenSearch stores and queries the data.
- Configure Kong's correlation ID plugin to generate a UUID in `X-Correlation-ID`, forward it to the scheduler pods, and return it to the web client. The plugin preserves a matching client-supplied header by default, so strip that header in Kong before the correlation ID plugin runs to ensure the gateway-generated ID is authoritative.
- Include the correlation ID and OpenTelemetry `trace_id`/`span_id` in structured logs. Keep the correlation ID for joining logs across the gateway and application; use trace context to follow timed operations and dependencies.
- Record timestamp, severity, environment, service/pod, route template, HTTP method/status, request duration, error code, and booking outcome. Never log passwords, access tokens, or unnecessary customer/vehicle personal data.
- Build OpenSearch dashboards for request health, average/peak request rate, average booking TPS, daily request volume, success/failure counts by status, latency percentiles, booking confirmations/conflicts/failures, and pod/database health. Treat expected booking conflicts (HTTP 409) separately from system errors.
- Create an OpenSearch alert monitor for at least three occurrences of the same normalized system-error fingerprint within a rolling five-minute window. Surface the alert in OpenSearch Dashboards; this design does not send email notifications.

### Booking correctness, security, and resilience

- The booking operation rechecks availability against the Aurora writer and commits the appointment and both resource assignments in one transaction. It uses idempotency keys so a retry after a network timeout does not create duplicate appointments.
- PostgreSQL exclusion constraints over half-open appointment intervals (`[start, end)`) prevent overlapping active bookings on the same bay or the same technician. The service can try another eligible resource pair if a candidate conflicts; if none is available, the customer gets a conflict response and can choose another time.
- Resource selection and database constraints are scoped to the dealership. Do not serialize every customer's request behind a single global dealership/slot lock.
- Read replicas can serve non-authoritative views; they must not be used for the final availability decision because replication can lag.
- Require authenticated access to customer data and bookings, enforce vehicle ownership, validate service eligibility, use TLS, least-privilege IAM roles for service accounts, secret rotation, audit logs, and edge/API rate limits.

### Scale and recovery

- Run the EKS cluster and application across at least three Availability Zones. Use readiness/liveness probes, pod disruption budgets, resource requests/limits, and autoscaling based on measured load.
- Use connection pooling to protect the database from connection spikes; evaluate Amazon RDS Proxy against load-test results. Scale read capacity separately from the booking writer.
- Start with one AWS region and a single authoritative database writer for booking consistency. Use multi-AZ failover, point-in-time recovery, and cross-region backups or a warm recovery target. Do not use active-active booking writes across regions until conflict ownership is explicitly designed.
- Run Kong and its public ALB across multiple Availability Zones, independently from EKS. This isolates gateway scaling and operations from scheduler deployments, at the cost of an extra network hop and separate gateway capacity to operate.
- Instrument booking success/conflict rates, API latency, and database lock waits. Set explicit availability, latency, recovery-time, and recovery-point objectives before production launch.
- “One million users” is not a capacity target by itself. Size pod counts and database capacity from expected peak concurrent users, availability searches, bookings per second, and load tests. If the service later outgrows one database cluster, partition by dealership while keeping each dealership's booking and resource records in one consistency boundary.

## 6. How GenAI assisted the design phase

I used GenAI to widen and accelerate my design exploration, while keeping responsibility for the requirements, trade-offs, and final decisions.

1. **AI as a design collaborator, not the decision-maker.** I used AI to develop alternatives and explain consequences while retaining responsibility for the requirements, trade-offs, and final decisions. I reviewed its suggestions and corrected assumptions that were outside the agreed scope.
2. **Simulating production and customer scenarios.** I used AI to reason about concurrency, customer impact, and capacity assumptions. The design uses database constraints to prevent overbooking, returns HTTP 409 for a conflicting booking, and bases capacity planning on workload measures rather than registered-user count alone.
3. **Using AI to draw and document the design.** AI helped draft the use-case and AWS production architecture diagrams and organize the design document. I reviewed and refined the assets to ensure they reflected the selected architecture and requirements.
4. **Asking AI to challenge my ideas from multiple angles.** I used AI to assess proposals from the perspectives of customer impact, concurrency correctness, and operational cost, rather than simply seeking agreement.

## 7. Challenge requirement coverage

| Scenario A requirement | Design response |
|---|---|
| Request a service for a specific vehicle, service, dealership, and desired time | Authenticated booking request identifies the vehicle, selected dealership, service or custom description, and interval. |
| Check a service bay and qualified technician for the full service duration | Availability checks dealership-scoped bays and service-eligible technicians for the complete interval; database constraints protect the final booking under concurrency. |
| Persist a confirmed appointment associating customer, vehicle, technician, and bay | One transaction persists the appointment with customer, vehicle, service, dealership, bay, technician, time, and status. |

