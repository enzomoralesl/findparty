package com.findparty.api.integration.events;

import java.time.Instant;

public record EventQuery(String cityName,
                         double latitude,
                         double longitude,
                         int radiusKm,
                         Instant from,
                         Instant to) {
}
