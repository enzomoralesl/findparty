package com.findparty.api.repository.party;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.findparty.api.model.party.AgeRating;
import com.findparty.api.model.party.PartyStatus;
import org.jspecify.annotations.Nullable;

/**
 * Critérios já validados/normalizados pelo service.
 * {@code from}: festas que terminam a partir deste instante; {@code to}: que começam até este instante.
 */
public record PartySearchCriteria(
        @Nullable String cityNormalized,
        @Nullable Instant from,
        @Nullable Instant to,
        @Nullable Double latitude,
        @Nullable Double longitude,
        @Nullable Double radiusMeters,
        List<String> genreSlugs,
        @Nullable BigDecimal priceMax,
        boolean freeOnly,
        @Nullable AgeRating ageRating,
        @Nullable String text,
        PartyStatus status,
        boolean trendingOnly,
        SortKey sort) {

    public enum SortKey {
        DATE, POPULARITY, RATING, DISTANCE, TRENDING
    }

    public boolean hasPoint() {
        return latitude != null && longitude != null;
    }
}
