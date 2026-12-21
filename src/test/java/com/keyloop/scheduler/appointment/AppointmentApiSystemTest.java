package com.keyloop.scheduler.appointment;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

@Testcontainers
@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("local")
class AppointmentApiSystemTest {

    private static final String CUSTOMER_ONE = "10000000-0000-4000-8000-000000000001";
    private static final String CUSTOMER_TWO = "10000000-0000-4000-8000-000000000002";
    private static final String VEHICLE_ONE = "60000000-0000-4000-8000-000000000001";
    private static final String VEHICLE_ALEX_TWO = "60000000-0000-4000-8000-000000000002";
    private static final String VEHICLE_TWO = "60000000-0000-4000-8000-000000000003";
    private static final String DEALERSHIP_ONE = "20000000-0000-4000-8000-000000000001";
    private static final String DEALERSHIP_TWO = "20000000-0000-4000-8000-000000000002";
    private static final String OIL_CHANGE = "30000000-0000-4000-8000-000000000001";
    private static final Pattern ID_PATTERN = Pattern.compile("\"id\":\"([^\"]+)\"");

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-bookworm")
            .withDatabaseName("scheduler")
            .withUsername("scheduler")
            .withPassword("test-password");

    private static final HttpClient HTTP_CLIENT = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void clearAppointments() {
        jdbcTemplate.update("DELETE FROM appointments");
    }

    @Test
    void seededHttpFlowCreatesRealAppointmentsAndEnforcesOwnership() throws Exception {
        assertThat(count("customers")).isEqualTo(2);
        assertThat(count("dealerships")).isEqualTo(2);
        assertThat(count("service_types")).isEqualTo(4);
        assertThat(count("appointments")).isZero();

        HttpResponse<String> demoUi = get("/", Map.of());
        assertThat(demoUi.statusCode()).isEqualTo(200);
        assertThat(demoUi.headers().firstValue("Content-Type").orElse(""))
                .contains("text/html");
        assertThat(demoUi.body())
                .contains("Make every service", "Check availability", "My appointments");
        assertThat(get("/app.js", Map.of()).statusCode()).isEqualTo(200);

        HttpResponse<String> health = get("/actuator/health", Map.of());
        assertThat(health.statusCode()).isEqualTo(200);
        assertThat(health.body()).contains("\"status\":\"UP\"");
        assertThat(get("/api/v1/dealerships", Map.of()).body()).contains("Central Service Centre");
        assertThat(get("/api/v1/dealerships/" + DEALERSHIP_TWO + "/services", Map.of())
                .body()).contains("Oil change");
        assertThat(get("/api/v1/vehicles", Map.of("X-User-Id", CUSTOMER_ONE))
                .body()).contains("LOCAL-001", "LOCAL-002").doesNotContain("LOCAL-003");
        assertThat(get("/api/v1/appointments", Map.of("X-User-Id", CUSTOMER_ONE)).body()).isEqualTo("[]");

        String requestBody = fixedRequest(VEHICLE_ONE, "2030-01-08T09:00:00Z");
        HttpResponse<String> availability = availabilityRequest();
        assertThat(availability.body()).contains("\"available\":true");
        assertThat(count("appointments")).isZero();

        Map<String, String> firstHeaders = Map.of("X-User-Id", CUSTOMER_ONE);
        HttpResponse<String> first = post("/api/v1/appointments", firstHeaders, requestBody, 201);
        String appointmentId = jsonId(first.body());
        assertThat(first.body()).contains("\"status\":\"CONFIRMED\"");

        HttpResponse<String> wrongOwner = post(
                "/api/v1/appointments",
                Map.of("X-User-Id", CUSTOMER_ONE),
                fixedRequest(VEHICLE_TWO, "2030-01-08T11:00:00Z"),
                404
        );
        assertThat(wrongOwner.body()).contains("Vehicle was not found");

        HttpResponse<String> otherCustomerRead = get(
                "/api/v1/appointments/" + appointmentId,
                Map.of("X-User-Id", CUSTOMER_TWO)
        );
        assertThat(otherCustomerRead.statusCode()).isEqualTo(404);
        assertThat(get("/api/v1/appointments", Map.of("X-User-Id", CUSTOMER_TWO)).body()).isEqualTo("[]");
        assertThat(count("appointments")).isEqualTo(1);
    }

    @Test
    void repeatedHttpBookingRequestsAreDistinctWhenResourcesRemain() throws Exception {
        Map<String, String> headers = Map.of("X-User-Id", CUSTOMER_ONE);
        String requestBody = fixedRequest(VEHICLE_ONE, DEALERSHIP_ONE, "2030-01-08T09:00:00Z");

        HttpResponse<String> first = post("/api/v1/appointments", headers, requestBody, 201);
        HttpResponse<String> second = post("/api/v1/appointments", headers, requestBody, 201);

        assertThat(jsonId(second.body())).isNotEqualTo(jsonId(first.body()));
        assertThat(count("appointments")).isEqualTo(2);
    }

    @Test
    void simultaneousClaimsForSingleResourcePairCannotOverbook() throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        assertThat(countFor("service_bays", DEALERSHIP_TWO)).isEqualTo(1);
        assertThat(countFor("technicians", DEALERSHIP_TWO)).isEqualTo(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> compete(
                    ready,
                    start,
                    CUSTOMER_ONE,
                    VEHICLE_ONE,
                    DEALERSHIP_TWO
            ));
            var second = executor.submit(() -> compete(
                    ready,
                    start,
                    CUSTOMER_TWO,
                    VEHICLE_TWO,
                    DEALERSHIP_TWO
            ));

            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            HttpResponse<String> firstResponse = first.get(30, TimeUnit.SECONDS);
            HttpResponse<String> secondResponse = second.get(30, TimeUnit.SECONDS);

            assertThat(java.util.List.of(firstResponse.statusCode(), secondResponse.statusCode()))
                    .as("responses: %s / %s", firstResponse.body(), secondResponse.body())
                    .containsExactlyInAnyOrder(201, 409);
            assertThat(count("appointments")).isEqualTo(1);
        }
    }

    @Test
    void concurrentClaimsTryAnotherResourcePairBeforeConflicting() throws Exception {
        CountDownLatch ready = new CountDownLatch(3);
        CountDownLatch start = new CountDownLatch(1);
        assertThat(countFor("service_bays", DEALERSHIP_ONE)).isEqualTo(2);
        assertThat(countFor("technicians", DEALERSHIP_ONE)).isEqualTo(2);
        try (var executor = Executors.newFixedThreadPool(3)) {
            var first = executor.submit(() -> compete(
                    ready, start, CUSTOMER_ONE, VEHICLE_ONE, DEALERSHIP_ONE));
            var second = executor.submit(() -> compete(
                    ready, start, CUSTOMER_ONE, VEHICLE_ALEX_TWO, DEALERSHIP_ONE));
            var third = executor.submit(() -> compete(
                    ready, start, CUSTOMER_TWO, VEHICLE_TWO, DEALERSHIP_ONE));

            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            var responses = java.util.List.of(
                    first.get(30, TimeUnit.SECONDS),
                    second.get(30, TimeUnit.SECONDS),
                    third.get(30, TimeUnit.SECONDS)
            );

            assertThat(responses.stream().map(HttpResponse::statusCode).toList())
                    .as("responses: %s", responses.stream().map(HttpResponse::body).toList())
                    .containsExactlyInAnyOrder(201, 201, 409);
            assertThat(count("appointments")).isEqualTo(2);
        }
    }

    @Test
    void invalidTimesAndMissingUserHeaderReturnClientErrors() throws Exception {
        HttpResponse<String> invalidTime = post(
                "/api/v1/availability",
                Map.of(),
                """
                {"dealershipId":"%s","serviceTypeId":"%s","startsAt":"2030-01-08T09:15:00Z"}
                """.formatted(DEALERSHIP_TWO, OIL_CHANGE),
                400
        );
        assertThat(invalidTime.body()).contains("30-minute");

        HttpResponse<String> missingIdentity = post(
                "/api/v1/appointments",
                Map.of(),
                fixedRequest(VEHICLE_ONE, "2030-01-08T09:00:00Z"),
                400
        );
        assertThat(missingIdentity.body()).contains("X-User-Id");
        assertThat(count("appointments")).isZero();
    }

    private HttpResponse<String> compete(
            CountDownLatch ready,
            CountDownLatch start,
            String customerId,
            String vehicleId,
            String dealershipId
    ) throws Exception {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Concurrent test did not release its start gate.");
        }
        return post(
                "/api/v1/appointments",
                Map.of("X-User-Id", customerId),
                fixedRequest(vehicleId, dealershipId, "2030-01-08T09:00:00Z"),
                null
        );
    }

    private HttpResponse<String> availabilityRequest() throws Exception {
        return post(
                "/api/v1/availability",
                Map.of(),
                """
                {"dealershipId":"%s","serviceTypeId":"%s","startsAt":"2030-01-08T09:00:00Z"}
                """.formatted(DEALERSHIP_TWO, OIL_CHANGE),
                200
        );
    }

    private HttpResponse<String> get(String path, Map<String, String> headers) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path)).GET();
        headers.forEach(request::header);
        return HTTP_CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(
            String path,
            Map<String, String> headers,
            String body,
            Integer expectedStatus
    ) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        headers.forEach(request::header);
        HttpResponse<String> response = HTTP_CLIENT.send(
                request.build(),
                HttpResponse.BodyHandlers.ofString()
        );
        if (expectedStatus != null) {
            assertThat(response.statusCode())
                    .as("response body: %s", response.body())
                    .isEqualTo(expectedStatus);
        }
        return response;
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private int countFor(String table, String dealershipId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + table + " WHERE dealership_id = ?",
                Integer.class,
                UUID.fromString(dealershipId)
        );
    }

    private static String fixedRequest(String vehicleId, String startsAt) {
        return fixedRequest(vehicleId, DEALERSHIP_TWO, startsAt);
    }

    private static String fixedRequest(String vehicleId, String dealershipId, String startsAt) {
        return """
                {"vehicleId":"%s","dealershipId":"%s","serviceTypeId":"%s","startsAt":"%s"}
                """.formatted(vehicleId, dealershipId, OIL_CHANGE, startsAt);
    }

    private static String jsonId(String body) {
        Matcher matcher = ID_PATTERN.matcher(body);
        if (!matcher.find()) {
            throw new AssertionError("Response did not contain an appointment ID: " + body);
        }
        return matcher.group(1);
    }

}
