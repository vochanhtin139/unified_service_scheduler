package com.keyloop.scheduler.appointment;

import com.keyloop.scheduler.api.AvailabilityRequest;
import com.keyloop.scheduler.api.CreateAppointmentRequest;
import com.keyloop.scheduler.availability.AppointmentRepository;
import com.keyloop.scheduler.availability.AvailabilityService;
import com.keyloop.scheduler.catalog.CatalogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.NONE;

@Testcontainers
@SpringBootTest(webEnvironment = NONE)
@ActiveProfiles("local")
class PostgresAppointmentComponentTest {

    private static final UUID CUSTOMER_ONE = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID CUSTOMER_TWO = UUID.fromString("10000000-0000-4000-8000-000000000002");
    private static final UUID VEHICLE_ONE = UUID.fromString("60000000-0000-4000-8000-000000000001");
    private static final UUID VEHICLE_TWO = UUID.fromString("60000000-0000-4000-8000-000000000003");
    private static final UUID DEALERSHIP_TWO = UUID.fromString("20000000-0000-4000-8000-000000000002");
    private static final UUID OIL_CHANGE = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final OffsetDateTime START = OffsetDateTime.parse("2030-01-08T09:00:00Z");

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-bookworm")
            .withDatabaseName("scheduler")
            .withUsername("scheduler")
            .withPassword("test-password");

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CatalogRepository catalogRepository;

    @Autowired
    private AppointmentRepository appointmentRepository;

    @Autowired
    private AvailabilityService availabilityService;

    @Autowired
    private AppointmentService appointmentService;

    @BeforeEach
    void clearAppointmentsAndTemporaryResources() {
        jdbcTemplate.update("DELETE FROM appointments");
        jdbcTemplate.update("""
                DELETE FROM technician_service_eligibility
                WHERE technician_id IN (
                    SELECT id FROM technicians WHERE full_name = 'Test alternate technician'
                )
                """);
        jdbcTemplate.update("DELETE FROM technicians WHERE full_name = 'Test alternate technician'");
        jdbcTemplate.update("DELETE FROM service_bays WHERE name = 'Test alternate bay'");
    }

    @Test
    void localProfileSeedsReferenceDataButNoAppointments() {
        assertThat(count("customers")).isEqualTo(2);
        assertThat(count("vehicles")).isEqualTo(3);
        assertThat(count("dealerships")).isEqualTo(2);
        assertThat(count("service_types")).isEqualTo(4);
        assertThat(count("appointments")).isZero();
        assertThat(catalogRepository.findDealerships()).hasSize(2);
    }

    @Test
    void availabilityReadsPostgresAndNeverReservesResources() {
        var result = availabilityService.check(new AvailabilityRequest(
                DEALERSHIP_TWO,
                OIL_CHANGE,
                START,
                null,
                null
        ));

        assertThat(result.available()).isTrue();
        assertThat(appointmentRepository.findAvailablePairs(
                DEALERSHIP_TWO,
                OIL_CHANGE,
                result.startsAt(),
                result.endsAt()
        )).hasSize(1);
        assertThat(count("appointments")).isZero();
    }

    @Test
    void transactionPersistsOneBookingAndReplaysTheSameIdempotencyKey() {
        CreateAppointmentRequest request = request(VEHICLE_ONE, DEALERSHIP_TWO, START);

        AppointmentView first = appointmentService.create(CUSTOMER_ONE, "component-idempotency", request);
        AppointmentView replay = appointmentService.create(CUSTOMER_ONE, "component-idempotency", request);

        assertThat(replay.id()).isEqualTo(first.id());
        assertThat(count("appointments")).isEqualTo(1);
        assertThatThrownBy(() -> appointmentService.create(
                CUSTOMER_ONE,
                "component-idempotency",
                request(VEHICLE_ONE, DEALERSHIP_TWO, START.plusHours(1))
        )).isInstanceOf(com.keyloop.scheduler.common.BookingConflictException.class);
        assertThat(count("appointments")).isEqualTo(1);
    }

    @Test
    void postgresExclusionConstraintsProtectBaysAndTechniciansIndependently() {
        AppointmentView baseline = appointmentService.create(
                CUSTOMER_ONE,
                "constraint-baseline",
                request(VEHICLE_ONE, DEALERSHIP_TWO, START)
        );
        UUID alternateBay = UUID.randomUUID();
        UUID alternateTechnician = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO service_bays (id, dealership_id, name) VALUES (?, ?, ?)",
                alternateBay,
                DEALERSHIP_TWO,
                "Test alternate bay"
        );
        jdbcTemplate.update(
                "INSERT INTO technicians (id, dealership_id, full_name) VALUES (?, ?, ?)",
                alternateTechnician,
                DEALERSHIP_TWO,
                "Test alternate technician"
        );
        jdbcTemplate.update(
                "INSERT INTO technician_service_eligibility (technician_id, service_type_id) VALUES (?, ?)",
                alternateTechnician,
                OIL_CHANGE
        );

        assertConstraintViolation(
                () -> insertRaw(CUSTOMER_TWO, VEHICLE_TWO, DEALERSHIP_TWO, baseline.serviceBayId(),
                        alternateTechnician, "constraint-bay-overlap"),
                "appointments_bay_no_overlap"
        );
        assertConstraintViolation(
                () -> insertRaw(CUSTOMER_TWO, VEHICLE_TWO, DEALERSHIP_TWO, alternateBay,
                        baseline.technicianId(), "constraint-technician-overlap"),
                "appointments_technician_no_overlap"
        );
        assertThat(count("appointments")).isEqualTo(1);
    }

    @Test
    void foreignKeysPreventCrossCustomerAndCrossDealershipAssignments() {
        assertConstraintViolation(
                () -> insertRaw(CUSTOMER_ONE, VEHICLE_TWO, DEALERSHIP_TWO,
                        UUID.fromString("40000000-0000-4000-8000-000000000003"),
                        UUID.fromString("50000000-0000-4000-8000-000000000003"),
                        "wrong-vehicle-owner"),
                "appointments_vehicle_owner_fk"
        );
        assertConstraintViolation(
                () -> insertRaw(CUSTOMER_ONE, VEHICLE_ONE, DEALERSHIP_TWO,
                        UUID.fromString("40000000-0000-4000-8000-000000000001"),
                        UUID.fromString("50000000-0000-4000-8000-000000000003"),
                        "wrong-dealership-bay"),
                "appointments_dealership_bay_fk"
        );
        assertThat(count("appointments")).isZero();
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private void insertRaw(
            UUID customerId,
            UUID vehicleId,
            UUID dealershipId,
            UUID bayId,
            UUID technicianId,
            String idempotencyKey
    ) {
        jdbcTemplate.update("""
                INSERT INTO appointments (
                    id, customer_id, vehicle_id, dealership_id, service_type_id,
                    custom_service, custom_service_description, duration_minutes,
                    service_bay_id, technician_id, starts_at, ends_at, idempotency_key
                ) VALUES (?, ?, ?, ?, ?, FALSE, NULL, 60, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                customerId,
                vehicleId,
                dealershipId,
                OIL_CHANGE,
                bayId,
                technicianId,
                Timestamp.from(START.toInstant()),
                Timestamp.from(START.plusHours(1).toInstant()),
                idempotencyKey
        );
    }

    private static CreateAppointmentRequest request(
            UUID vehicleId,
            UUID dealershipId,
            OffsetDateTime startsAt
    ) {
        return new CreateAppointmentRequest(vehicleId, dealershipId, OIL_CHANGE, startsAt, null, null);
    }

    private static void assertConstraintViolation(
            org.assertj.core.api.ThrowableAssert.ThrowingCallable action,
            String constraintName
    ) {
        assertThatThrownBy(action)
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class)
                .satisfies(exception -> {
                    Throwable cause = exception;
                    while (cause != null && !(cause instanceof PSQLException)) {
                        cause = cause.getCause();
                    }
                    assertThat(cause).isInstanceOf(PSQLException.class);
                    assertThat(((PSQLException) cause).getServerErrorMessage().getConstraint())
                            .isEqualTo(constraintName);
                });
    }
}
