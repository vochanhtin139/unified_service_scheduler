package com.keyloop.scheduler.availability;

import com.keyloop.scheduler.catalog.Dealership;
import com.keyloop.scheduler.catalog.ServiceType;
import com.keyloop.scheduler.common.BadRequestException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

@Component
public class AppointmentRules {

    public NormalizedAppointment normalize(
            Dealership dealership,
            ServiceType serviceType,
            OffsetDateTime requestedStart,
            OffsetDateTime requestedEnd,
            String requestedDescription
    ) {
        if (requestedStart == null) {
            throw new BadRequestException("startsAt is required.");
        }

        ZoneId zone = ZoneId.of(dealership.timeZone());
        ZonedDateTime localStart = requestedStart.atZoneSameInstant(zone);
        requireHalfHourBoundary(localStart, "startsAt");

        String description = normalizeDescription(requestedDescription);
        if (serviceType.customService() && description == null) {
            throw new BadRequestException("customServiceDescription is required for a custom service.");
        }
        if (!serviceType.customService() && description != null) {
            throw new BadRequestException("customServiceDescription is only allowed for a custom service.");
        }

        var startInstant = requestedStart.toInstant();
        var endInstant = resolveEnd(serviceType, requestedEnd, startInstant);
        ZonedDateTime localEnd = endInstant.atZone(zone);
        requireHalfHourBoundary(localEnd, "endsAt");

        if (!localStart.toLocalDate().equals(localEnd.toLocalDate())) {
            throw new BadRequestException("An appointment must start and end on the same dealership-local day.");
        }

        Duration duration = Duration.between(startInstant, endInstant);
        if (duration.isNegative() || duration.isZero()
                || duration.getNano() != 0
                || duration.getSeconds() % 60 != 0) {
            throw new BadRequestException("endsAt must be after startsAt with whole-minute precision.");
        }
        long durationMinutes = duration.toMinutes();
        if (durationMinutes < 30 || durationMinutes > 480 || durationMinutes % 30 != 0) {
            throw new BadRequestException("Appointment duration must be between 30 and 480 minutes in 30-minute increments.");
        }

        return new NormalizedAppointment(
                startInstant,
                endInstant,
                localStart.toLocalDate(),
                localStart.toLocalTime(),
                localEnd.toLocalTime(),
                Math.toIntExact(durationMinutes),
                description
        );
    }

    private static java.time.Instant resolveEnd(
            ServiceType serviceType,
            OffsetDateTime requestedEnd,
            java.time.Instant startInstant
    ) {
        if (serviceType.customService()) {
            if (requestedEnd == null) {
                throw new BadRequestException("endsAt is required for a custom service.");
            }
            return requestedEnd.toInstant();
        }

        var expectedEnd = startInstant.plus(Duration.ofMinutes(serviceType.durationMinutes()));
        if (requestedEnd != null && !requestedEnd.toInstant().equals(expectedEnd)) {
            throw new BadRequestException("endsAt must match the selected service's fixed duration.");
        }
        return expectedEnd;
    }

    private static String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        String normalized = description.trim();
        if (normalized.length() < 3 || normalized.length() > 200) {
            throw new BadRequestException("customServiceDescription must be between 3 and 200 characters.");
        }
        return normalized;
    }

    private static void requireHalfHourBoundary(ZonedDateTime value, String field) {
        if (value.getMinute() % 30 != 0 || value.getSecond() != 0 || value.getNano() != 0) {
            throw new BadRequestException(field + " must align to a 30-minute increment.");
        }
    }
}
