package com.keyloop.scheduler.catalog;

import java.util.UUID;

public record Dealership(UUID id, String name, String timeZone) {

    public DealershipView toView() {
        return new DealershipView(id, name, timeZone);
    }
}
