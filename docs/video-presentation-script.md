# Keyloop Scenario A — Video Presentation Script

- **Target length:** approximately 7½ minutes
- **AI collaboration section:** approximately 1½ minutes
- **Slide deck:** `.lavish/keyloop-video-presentation.html`

Open [`keyloop-video-presentation.html`](./keyloop-video-presentation.html) in a browser and advance with the arrow keys or Space. Print from the browser if you need a PDF copy. Replace **[Your Name]** before recording. The demo creates a real appointment in the local database; do not run `./run-local.sh down --volumes` unless you intentionally want to erase local data.

## 0:00–0:35 — Slide 1: Introduction

Hi, I’m **[Your Name]**. For the Keyloop assessment, I chose Scenario A: the Unified Service Scheduler. The challenge is to replace manual service booking with a system that can confirm a visit only when both the right service bay and a technician qualified for that service are available. I’ll show the design, how I implemented that guarantee, how I worked with AI, and a short live walkthrough.

## 0:35–1:20 — Slide 2: The business rule

The request brings together a customer’s vehicle, a service, a dealership, and a desired time. The key constraint is that availability must cover the entire service duration, not just the appointment start. Both resources must be free: a bay and a qualified technician, at the selected dealership.

Only then should the system persist a confirmed appointment that connects the customer, vehicle, service, dealership, bay, technician, and interval. Checking availability is advisory; it does not hold capacity. That distinction shapes both the customer experience and the backend design.

## 1:20–2:20 — Slide 3: System design

The production design is an AWS target: requests go through CloudFront and edge protection directly to a protected Kong origin outside EKS, then through a private load balancer to stateless Spring Boot scheduler pods. Aurora PostgreSQL is the booking source of truth. Cognito handles production identity, and OpenTelemetry sends service telemetry to OpenSearch. I omitted the public ALB because there is one Kong instance and the private NLB already provides the path into the scheduler service.

I kept local development deliberately smaller. Docker Compose starts the real Spring Boot service and PostgreSQL with one command. The sample customer header is only a local demo identity selector; I did not pretend it was production authentication or mock the excluded cloud services.

## 2:20–3:25 — Slide 4: Booking correctness

At booking time, the API validates ownership, the dealership’s service offering, the interval, business hours, and technician eligibility again. It then assigns a bay and a qualified technician in one transaction.

A read-before-write check by itself is unsafe: two requests can both see the same resources as free. PostgreSQL exclusion constraints reject overlapping bay or technician intervals. If a concurrent insert loses with the exclusion conflict, the service tries another eligible pair in that same booking attempt. If no pair remains, it returns HTTP 409 and leaves no partial appointment.

Availability remains a snapshot, and each booking POST is a separate attempt. There is no request idempotency or duplicate suppression in this design.

## 3:25–4:15 — Slide 5: Implementation and evidence

The implementation uses Java 21, Spring Boot, REST and JSON, Flyway, PostgreSQL 17, and Docker Compose. A fresh local database receives reference data for customers, vehicles, dealerships, services, bays, technicians, eligibility, and hours—but no appointments. Appointments are created through the real API.

The API supports catalogues, customer-owned vehicles, availability, booking, and customer-scoped appointment reads. The browser demo calls those same endpoints. I verified the rules at three levels: unit tests, PostgreSQL component tests, and HTTP system tests. All 16 tests passed, including concurrency cases with one available pair and with multiple pairs.

## 4:15–5:45 — Slide 6: AI collaboration

I treated AI as a design collaborator, not the decision-maker. I used it to simulate production cases and challenge assumptions—for example, two customers racing for the last bay and technician, a technician who is not qualified, or an interval that crosses a scheduling boundary. Those scenarios helped expose why an availability check cannot be the final guarantee and why the database must enforce resource exclusivity.

I also asked AI to compare options such as temporary holds, queues, and first-confirmed-wins, and to argue against my preferred design. I reviewed the business consequences and made the decisions myself. One concrete example is request idempotency: after clarifying that this system has no retry mechanism, I chose to remove request-level deduplication rather than let an AI-generated assumption expand the design.

AI helped draft and refine the use-case and architecture diagrams and organize the implementation documentation. During implementation, my workflow is sequential: fresh-context code review, manual API checks, unit, component, and system tests, documentation in OpenSpec, then linting and optional CI. A failure stops the pipeline. I remain the final reviewer.

I also use AXI and RTK to summarize command output and filter nonessential details. The goal is to spend fewer tokens on terminal noise while preserving the errors and evidence needed to make a decision.

## 5:45–7:05 — Slide 7: Application demo

**Live actions — keep the narration flexible while the screen changes:**

1. Switch to the local application and point out that the UI reports the API connection and offers a demo customer selector.
2. Select a dealership, a vehicle owned by the selected customer, a service, and a future weekday time.
3. Click **Confirm appointment**. Explain that the API checks capacity, assigns an eligible bay and technician, and persists the appointment in one transaction. If the slot has filled, show the conflict message and choose another time rather than presenting it as booked.
5. Open **My appointments**, select the new appointment, and show its status and assigned bay and technician.
6. Switch to the other demo customer and point out that appointment reads are scoped to that customer.

The local database may already contain appointments from earlier demos. A fresh database starts with none; this walkthrough uses real appointments either way, not fabricated UI records.

## 7:05–7:55 — Slide 8: Learning and close

The first challenge was understanding the business before writing code. I had to think from both sides: as a customer, what makes a service appointment clear and dependable? As a dealership, what capacity, information and constraints are needed to deliver it? Tracing the end-to-end journey helped me consider exceptions, not just the happy path.

My second challenge was thinking beyond functionality. A system also needs maintainability, reliability, observability and scalability, and those qualities involve trade-offs. This demo shows a working core flow, but I have not proven it can serve millions of users. That is an area I want to develop by learning how large platforms such as Netflix, Spotify and Twitter approach these problems, then applying ideas that fit the requirements.

My main lesson is to understand the business first and make design choices honestly, based on evidence. Thank you for watching.
