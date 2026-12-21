package com.keyloop.scheduler.availability;

import java.time.Instant;

public record AvailabilityView(
        boolean available,
        Instant startsAt,
        Instant endsAt,
        int durationMinutes,
        String reason
) {
}
