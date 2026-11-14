package com.findparty.api.dto.request.party;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import com.findparty.api.model.party.AgeRating;
import org.jspecify.annotations.Nullable;

/**
 * Query params de GET /parties. {@code sort}: date (padrão), popularity, rating, distance (exige lat/lng).
 * Sem {@code from}, retorna festas futuras ou em andamento.
 */
public record PartySearchParams(
        @Nullable @Size(max = 100) String city,
        @Nullable Instant from,
        @Nullable Instant to,
        @Nullable @DecimalMin("-90") @DecimalMax("90") Double lat,
        @Nullable @DecimalMin("-180") @DecimalMax("180") Double lng,
        @Nullable @DecimalMin("0.1") @DecimalMax("100") Double radiusKm,
        @Nullable @Size(max = 10) List<String> genres,
        @Nullable @PositiveOrZero BigDecimal priceMax,
        @Nullable Boolean free,
        @Nullable AgeRating ageRating,
        @Nullable @Size(max = 100) String q,
        @Nullable @Pattern(regexp = "date|popularity|rating|distance",
                message = "valores aceitos: date, popularity, rating, distance") String sort) {

    public static PartySearchParams empty() {
        return new PartySearchParams(null, null, null, null, null, null, null, null, null, null, null, null);
    }
}
