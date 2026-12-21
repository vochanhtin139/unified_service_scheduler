package com.keyloop.scheduler.appointment;

import java.time.Instant;
import java.util.UUID;

public record AppointmentRecord(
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
        Instant createdAt,
        String idempotencyKey
) {

    public AppointmentView toView() {
        return new AppointmentView(
                id,
                customerId,
                vehicleId,
                dealershipId,
                serviceTypeId,
                customServiceDescription,
                durationMinutes,
                serviceBayId,
                technicianId,
                startsAt,
                endsAt,
                createdAt,
                "CONFIRMED"
        );
    }
}
