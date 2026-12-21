package com.keyloop.scheduler.availability;

import java.util.UUID;

public record ResourcePair(UUID serviceBayId, UUID technicianId) {
}
