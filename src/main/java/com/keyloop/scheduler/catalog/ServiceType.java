package com.keyloop.scheduler.catalog;

import java.util.UUID;

public record ServiceType(
        UUID id,
        String code,
        String name,
        Integer durationMinutes,
        boolean customService
) {

    public ServiceTypeView toView() {
        return new ServiceTypeView(id, code, name, durationMinutes, customService);
    }
}
