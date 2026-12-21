package com.keyloop.scheduler.appointment;

import java.time.Instant;
import java.util.UUID;

public record AppointmentView(
        UUID id,
        UUID customerId,
        UUID vehicleId,
        UUID dealershipId,
        UUID serviceTypeId,
        String customServiceDescription,
        int durationMinutes,
        UUID serviceBayId,
        UUID technicianId,
        Instant startsAt,
        Instant endsAt,
        Instant createdAt,
        String status
) {
}
