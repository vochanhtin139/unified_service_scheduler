package com.keyloop.scheduler.availability;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public record NormalizedAppointment(
        Instant startsAt,
        Instant endsAt,
        LocalDate localDate,
        LocalTime localStart,
        LocalTime localEnd,
        int durationMinutes,
        String customServiceDescription
) {

    public boolean fits(BusinessHours hours) {
        return hours != null && hours.contains(localStart, localEnd);
    }
}
