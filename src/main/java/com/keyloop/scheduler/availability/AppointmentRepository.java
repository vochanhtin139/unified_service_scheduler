package com.keyloop.scheduler.availability;

import com.keyloop.scheduler.appointment.AppointmentRecord;
import com.keyloop.scheduler.appointment.AppointmentDraft;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AppointmentRepository {

    private static final String CANDIDATE_SQL = """
            SELECT b.id AS service_bay_id, t.id AS technician_id
            FROM service_bays b
            JOIN technicians t ON t.dealership_id = b.dealership_id
            JOIN technician_service_eligibility eligibility
                ON eligibility.technician_id = t.id
                AND eligibility.service_type_id = ?
            WHERE b.dealership_id = ?
              AND NOT EXISTS (
                  SELECT 1
                  FROM appointments a
                  WHERE a.service_bay_id = b.id
                    AND tstzrange(a.starts_at, a.ends_at, '[)')
                        && tstzrange(?, ?, '[)')
              )
              AND NOT EXISTS (
                  SELECT 1
                  FROM appointments a
                  WHERE a.technician_id = t.id
                    AND tstzrange(a.starts_at, a.ends_at, '[)')
                        && tstzrange(?, ?, '[)')
              )
            ORDER BY b.id, t.id
            """;

    private static final RowMapper<ResourcePair> RESOURCE_PAIR_ROW_MAPPER = (rs, row) ->
            new ResourcePair(
                    rs.getObject("service_bay_id", UUID.class),
                    rs.getObject("technician_id", UUID.class)
            );

    private static final RowMapper<AppointmentRecord> APPOINTMENT_ROW_MAPPER = (rs, row) ->
            new AppointmentRecord(
                    rs.getObject("id", UUID.class),
                    rs.getObject("customer_id", UUID.class),
                    rs.getObject("vehicle_id", UUID.class),
                    rs.getObject("dealership_id", UUID.class),
                    rs.getObject("service_type_id", UUID.class),
                    rs.getBoolean("custom_service"),
                    rs.getString("custom_service_description"),
                    rs.getInt("duration_minutes"),
                    rs.getObject("service_bay_id", UUID.class),
                    rs.getObject("technician_id", UUID.class),
                    rs.getTimestamp("starts_at").toInstant(),
                    rs.getTimestamp("ends_at").toInstant(),
                    rs.getTimestamp("created_at").toInstant(),
                    rs.getString("idempotency_key")
            );

    private final JdbcTemplate jdbcTemplate;

    public AppointmentRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<BusinessHours> findBusinessHours(UUID dealershipId, LocalDate localDate) {
        return jdbcTemplate.query("""
                SELECT opens_at, closes_at
                FROM dealership_business_hours
                WHERE dealership_id = ? AND iso_day_of_week = ?
                """, (rs, row) -> new BusinessHours(
                rs.getTime("opens_at").toLocalTime(),
                rs.getTime("closes_at").toLocalTime()
        ), dealershipId, localDate.getDayOfWeek().getValue()).stream().findFirst();
    }

    public boolean hasAvailableResources(
            UUID dealershipId,
            UUID serviceTypeId,
            Instant startsAt,
            Instant endsAt
    ) {
        String sql = "SELECT EXISTS (SELECT 1 FROM (" + CANDIDATE_SQL + ") candidates)";
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                sql,
                Boolean.class,
                serviceTypeId,
                dealershipId,
                timestamp(startsAt),
                timestamp(endsAt),
                timestamp(startsAt),
                timestamp(endsAt)
        ));
    }

    public List<ResourcePair> findAvailablePairs(
            UUID dealershipId,
            UUID serviceTypeId,
            Instant startsAt,
            Instant endsAt
    ) {
        return jdbcTemplate.query(
                CANDIDATE_SQL,
                RESOURCE_PAIR_ROW_MAPPER,
                serviceTypeId,
                dealershipId,
                timestamp(startsAt),
                timestamp(endsAt),
                timestamp(startsAt),
                timestamp(endsAt)
        );
    }

    public void lockIdempotencyKey(UUID customerId, String idempotencyKey) {
        jdbcTemplate.query(
                "SELECT pg_advisory_xact_lock(hashtext(?), hashtext(?))",
                rs -> {
                },
                customerId.toString(),
                idempotencyKey
        );
    }

    public Optional<AppointmentRecord> findByIdempotencyKey(UUID customerId, String idempotencyKey) {
        return jdbcTemplate.query("""
                SELECT *
                FROM appointments
                WHERE customer_id = ? AND idempotency_key = ?
                """, APPOINTMENT_ROW_MAPPER, customerId, idempotencyKey).stream().findFirst();
    }

    public AppointmentRecord insert(AppointmentDraft appointment) {
        List<AppointmentRecord> inserted = jdbcTemplate.query("""
                INSERT INTO appointments (
                    id, customer_id, vehicle_id, dealership_id, service_type_id,
                    custom_service, custom_service_description, duration_minutes,
                    service_bay_id, technician_id, starts_at, ends_at, idempotency_key
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING *
                """,
                APPOINTMENT_ROW_MAPPER,
                appointment.id(),
                appointment.customerId(),
                appointment.vehicleId(),
                appointment.dealershipId(),
                appointment.serviceTypeId(),
                appointment.customService(),
                appointment.customServiceDescription(),
                appointment.durationMinutes(),
                appointment.serviceBayId(),
                appointment.technicianId(),
                timestamp(appointment.startsAt()),
                timestamp(appointment.endsAt()),
                appointment.idempotencyKey()
        );
        return inserted.getFirst();
    }

    public List<AppointmentRecord> findForCustomer(UUID customerId) {
        return jdbcTemplate.query("""
                SELECT *
                FROM appointments
                WHERE customer_id = ?
                ORDER BY starts_at, id
                """, APPOINTMENT_ROW_MAPPER, customerId);
    }

    public Optional<AppointmentRecord> findForCustomer(UUID customerId, UUID appointmentId) {
        return jdbcTemplate.query("""
                SELECT *
                FROM appointments
                WHERE customer_id = ? AND id = ?
                """, APPOINTMENT_ROW_MAPPER, customerId, appointmentId).stream().findFirst();
    }

    private static Timestamp timestamp(Instant value) {
        return Timestamp.from(value);
    }
}
