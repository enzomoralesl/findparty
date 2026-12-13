package com.findparty.api.dto.request.party;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import com.findparty.api.model.party.AgeRating;
import org.jspecify.annotations.Nullable;

/**
 * Query params de GET /parties.
 * <ul>
 *   <li>{@code sort}: date (padrão), popularity, rating, distance (exige lat/lng).</li>
 *   <li>Raio: {@code lat}, {@code lng} e {@code radiusKm} (padrão 25, máximo 100).</li>
 *   <li>Área do mapa: {@code minLat}, {@code minLng}, {@code maxLat}, {@code maxLng} (os quatro juntos).</li>
 *   <li>{@code organizer}: username do organizador; {@code venueId}: local cadastrado.</li>
 *   <li>Sem {@code from}, retorna festas futuras ou em andamento.</li>
 * </ul>
 */
public record PartySearchParams(
        @Nullable @Size(max = 100) String city,
        @Nullable Instant from,
        @Nullable Instant to,
        @Nullable @DecimalMin("-90") @DecimalMax("90") Double lat,
        @Nullable @DecimalMin("-180") @DecimalMax("180") Double lng,
        @Nullable @DecimalMin("0.1") @DecimalMax("100") Double radiusKm,
        @Nullable @DecimalMin("-90") @DecimalMax("90") Double minLat,
        @Nullable @DecimalMin("-180") @DecimalMax("180") Double minLng,
        @Nullable @DecimalMin("-90") @DecimalMax("90") Double maxLat,
        @Nullable @DecimalMin("-180") @DecimalMax("180") Double maxLng,
        @Nullable @Size(max = 10) List<String> genres,
        @Nullable @PositiveOrZero BigDecimal priceMax,
        @Nullable Boolean free,
        @Nullable AgeRating ageRating,
        @Nullable @Size(max = 100) String q,
        @Nullable @Size(max = 30) String organizer,
        @Nullable UUID venueId,
        @Nullable @Pattern(regexp = "date|popularity|rating|distance",
                message = "valores aceitos: date, popularity, rating, distance") String sort) {

    public boolean hasBox() {
        return minLat != null || minLng != null || maxLat != null || maxLng != null;
    }
}
