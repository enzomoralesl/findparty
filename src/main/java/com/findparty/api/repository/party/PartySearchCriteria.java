package com.findparty.api.repository.party;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.findparty.api.model.party.AgeRating;
import org.jspecify.annotations.Nullable;

/**
 * Critérios já validados e normalizados pelo service. Só festas PUBLICADA são buscadas.
 *
 * <p>Período: ou {@code from}/{@code to} (festas que terminam a partir de {@code from} e começam até
 * {@code to}), ou {@code zoneWindows}, uma janela por fuso horário, usada em "hoje" e "fim de semana" para
 * respeitar o fuso de cada festa.
 */
public record PartySearchCriteria(
        @Nullable String cityNormalized,
        @Nullable Instant from,
        @Nullable Instant to,
        List<ZoneWindow> zoneWindows,
        @Nullable Double latitude,
        @Nullable Double longitude,
        @Nullable Double radiusMeters,
        @Nullable BoundingBox box,
        List<String> genreSlugs,
        @Nullable BigDecimal priceMax,
        boolean freeOnly,
        @Nullable AgeRating ageRating,
        @Nullable String text,
        @Nullable Long organizerId,
        @Nullable Long venueId,
        boolean trendingOnly,
        SortKey sort,
        double ratingPriorMean,
        double ratingPriorWeight) {

    public enum SortKey {
        DATE, POPULARITY, RATING, DISTANCE, TRENDING
    }

    /** Janela de datas válida para as festas de um fuso horário. */
    public record ZoneWindow(String timezone, Instant from, Instant to) {
    }

    /** Área visível do mapa. */
    public record BoundingBox(double minLat, double minLng, double maxLat, double maxLng) {
    }

    public boolean hasPoint() {
        return latitude != null && longitude != null;
    }
}
