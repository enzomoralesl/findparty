package com.findparty.api.dto.request.party;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import com.findparty.api.model.party.AgeRating;
import com.findparty.api.model.party.PriceType;
import org.jspecify.annotations.Nullable;

/**
 * Local: informe {@code venueId} (local cadastrado) OU {@code venueName}, {@code city}, {@code latitude} e
 * {@code longitude}. Preço: {@code pricing} PAID exige {@code priceMin} e/ou {@code priceMax}; FREE e UNKNOWN
 * não aceitam valores.
 */
public record PartyCreateRequest(
        @NotBlank @Size(max = 150) String title,
        @Nullable @Size(max = 5000) String description,
        @NotNull Instant startsAt,
        @NotNull Instant endsAt,
        @Nullable @Size(max = 50) String timezone,
        @Nullable UUID venueId,
        @Nullable @Size(min = 1, max = 150) String venueName,
        @Nullable @Size(max = 300) String address,
        @Nullable @Size(min = 1, max = 100) String city,
        @Nullable @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @Nullable @DecimalMin("-180") @DecimalMax("180") Double longitude,
        @NotNull PriceType pricing,
        @Nullable @PositiveOrZero BigDecimal priceMin,
        @Nullable @PositiveOrZero BigDecimal priceMax,
        @Nullable @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @NotNull AgeRating ageRating,
        @Nullable @Size(max = 500) @Pattern(regexp = "^https://.+", message = "deve ser uma URL https") String ticketUrl,
        @NotNull @Size(min = 1, max = 5) List<@NotBlank String> genres,
        @Nullable @Size(max = 10) List<@NotBlank String> imageKeys,
        @Nullable @Size(max = 30) List<@NotBlank @Size(max = 100) String> lineup,
        @Nullable Boolean publish) {
}
