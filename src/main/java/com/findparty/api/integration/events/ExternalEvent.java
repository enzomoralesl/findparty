package com.findparty.api.integration.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Evento normalizado, independente do provedor. Sem {@code priceMin} e {@code priceMax} o preço é tratado
 * como não informado (não como gratuito). {@code venueExternalId} identifica o local no provedor, quando ele
 * informa.
 */
public record ExternalEvent(String provider,
                            String externalId,
                            String title,
                            @Nullable String description,
                            Instant startsAt,
                            Instant endsAt,
                            @Nullable String timezone,
                            @Nullable String venueExternalId,
                            String venueName,
                            @Nullable String address,
                            String city,
                            double latitude,
                            double longitude,
                            @Nullable BigDecimal priceMin,
                            @Nullable BigDecimal priceMax,
                            @Nullable String currency,
                            List<String> genreNames,
                            List<String> lineup,
                            boolean adultsOnly,
                            @Nullable String ticketUrl,
                            List<String> imageUrls,
                            Status status) {

    /** POSTPONED = adiado sem nova data; um evento remarcado volta como ACTIVE com as datas novas. */
    public enum Status {
        ACTIVE, POSTPONED, CANCELLED
    }
}
