package com.keyloop.scheduler.api;

import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;
import java.util.UUID;

public record CreateAppointmentRequest(
        @NotNull UUID vehicleId,
        @NotNull UUID dealershipId,
        @NotNull UUID serviceTypeId,
        @NotNull OffsetDateTime startsAt,
        OffsetDateTime endsAt,
        String customServiceDescription
) {
}
