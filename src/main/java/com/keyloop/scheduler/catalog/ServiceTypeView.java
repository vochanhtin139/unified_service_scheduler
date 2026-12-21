package com.keyloop.scheduler.catalog;

import java.util.UUID;

public record ServiceTypeView(
        UUID id,
        String code,
        String name,
        Integer durationMinutes,
        boolean customService
) {
}
