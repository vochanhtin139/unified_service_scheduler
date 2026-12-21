package com.keyloop.scheduler.catalog;

import java.util.UUID;

public record Vehicle(UUID id, UUID customerId, String make, String model, String registration) {

    public VehicleView toView() {
        return new VehicleView(id, make, model, registration);
    }
}
