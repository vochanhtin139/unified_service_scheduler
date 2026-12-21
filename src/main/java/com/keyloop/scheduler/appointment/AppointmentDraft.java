package com.keyloop.scheduler.appointment;

import java.time.Instant;
import java.util.UUID;

public record AppointmentDraft(
        UUID id,
        UUID customerId,
        UUID vehicleId,
        UUID dealershipId,
        UUID serviceTypeId,
        boolean customService,
        String customServiceDescription,
        int durationMinutes,
        UUID serviceBayId,
        UUID technicianId,
        Instant startsAt,
        Instant endsAt,
        String idempotencyKey
) {
}
