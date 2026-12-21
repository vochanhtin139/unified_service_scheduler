package com.keyloop.scheduler.catalog;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class CatalogRepository {

    private static final RowMapper<Dealership> DEALERSHIP_ROW_MAPPER = (rs, row) ->
            new Dealership(
                    rs.getObject("id", UUID.class),
                    rs.getString("name"),
                    rs.getString("time_zone")
            );

    private static final RowMapper<ServiceType> SERVICE_ROW_MAPPER = (rs, row) ->
            new ServiceType(
                    rs.getObject("id", UUID.class),
                    rs.getString("code"),
                    rs.getString("name"),
                    (Integer) rs.getObject("duration_minutes"),
                    rs.getBoolean("custom_service")
            );

    private static final RowMapper<Vehicle> VEHICLE_ROW_MAPPER = (rs, row) ->
            new Vehicle(
                    rs.getObject("id", UUID.class),
                    rs.getObject("customer_id", UUID.class),
                    rs.getString("make"),
                    rs.getString("model"),
                    rs.getString("registration")
            );

    private final JdbcTemplate jdbcTemplate;

    public CatalogRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Dealership> findDealerships() {
        return jdbcTemplate.query(
                "SELECT id, name, time_zone FROM dealerships ORDER BY name, id",
                DEALERSHIP_ROW_MAPPER
        );
    }

    public Optional<Dealership> findDealership(UUID dealershipId) {
        return jdbcTemplate.query(
                "SELECT id, name, time_zone FROM dealerships WHERE id = ?",
                DEALERSHIP_ROW_MAPPER,
                dealershipId
        ).stream().findFirst();
    }

    public List<ServiceType> findServices(UUID dealershipId) {
        return jdbcTemplate.query("""
                SELECT s.id, s.code, s.name, s.duration_minutes, s.custom_service
                FROM service_types s
                JOIN dealership_services ds ON ds.service_type_id = s.id
                WHERE ds.dealership_id = ?
                ORDER BY s.custom_service, s.name, s.id
                """, SERVICE_ROW_MAPPER, dealershipId);
    }

    public Optional<ServiceType> findService(UUID dealershipId, UUID serviceTypeId) {
        return jdbcTemplate.query("""
                SELECT s.id, s.code, s.name, s.duration_minutes, s.custom_service
                FROM service_types s
                JOIN dealership_services ds ON ds.service_type_id = s.id
                WHERE ds.dealership_id = ? AND s.id = ?
                """, SERVICE_ROW_MAPPER, dealershipId, serviceTypeId).stream().findFirst();
    }

    public boolean customerExists(UUID customerId) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM customers WHERE id = ?)",
                Boolean.class,
                customerId
        ));
    }

    public List<Vehicle> findVehicles(UUID customerId) {
        return jdbcTemplate.query("""
                SELECT id, customer_id, make, model, registration
                FROM vehicles
                WHERE customer_id = ?
                ORDER BY make, model, registration
                """, VEHICLE_ROW_MAPPER, customerId);
    }

    public Optional<Vehicle> findVehicle(UUID vehicleId, UUID customerId) {
        return jdbcTemplate.query("""
                SELECT id, customer_id, make, model, registration
                FROM vehicles
                WHERE id = ? AND customer_id = ?
                """, VEHICLE_ROW_MAPPER, vehicleId, customerId).stream().findFirst();
    }
}
