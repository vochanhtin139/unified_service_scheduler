package com.keyloop.scheduler.availability;

import java.time.LocalTime;

public record BusinessHours(LocalTime opensAt, LocalTime closesAt) {

    public boolean contains(LocalTime start, LocalTime end) {
        return !start.isBefore(opensAt) && !end.isAfter(closesAt);
    }
}
