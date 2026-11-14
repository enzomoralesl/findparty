package com.findparty.api.integration.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;

/** Evento normalizado, independente do provedor. */
public record ExternalEvent(String provider,
                            String externalId,
                            String title,
                            @Nullable String description,
                            Instant startsAt,
                            Instant endsAt,
                            @Nullable String timezone,
                            String venueName,
                            @Nullable String address,
                            String city,
                            double latitude,
                            double longitude,
                            @Nullable BigDecimal priceMin,
                            @Nullable BigDecimal priceMax,
                            @Nullable String currency,
                            List<String> genreNames,
                            boolean adultsOnly,
                            @Nullable String ticketUrl,
                            List<String> imageUrls,
                            boolean cancelled) {
}
