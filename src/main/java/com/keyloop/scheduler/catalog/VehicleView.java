package com.keyloop.scheduler.catalog;

import java.util.UUID;

public record VehicleView(UUID id, String make, String model, String registration) {
}
