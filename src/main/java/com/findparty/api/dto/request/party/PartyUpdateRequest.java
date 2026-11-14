package com.findparty.api.dto.request.party;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import com.findparty.api.model.party.AgeRating;
import org.jspecify.annotations.Nullable;

/** PATCH: campos nulos não são alterados. Latitude e longitude devem vir juntas. */
public record PartyUpdateRequest(
        @Nullable @Size(min = 1, max = 150) String title,
        @Nullable @Size(max = 5000) String description,
        @Nullable Instant startsAt,
        @Nullable Instant endsAt,
        @Nullable @Size(max = 50) String timezone,
        @Nullable @Size(min = 1, max = 150) String venueName,
        @Nullable @Size(max = 300) String address,
        @Nullable @Size(min = 1, max = 100) String city,
        @Nullable @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @Nullable @DecimalMin("-180") @DecimalMax("180") Double longitude,
        @Nullable @PositiveOrZero BigDecimal priceMin,
        @Nullable @PositiveOrZero BigDecimal priceMax,
        @Nullable @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @Nullable AgeRating ageRating,
        @Nullable @Size(max = 500) @Pattern(regexp = "^https://.+", message = "deve ser uma URL https") String ticketUrl,
        @Nullable @Size(min = 1, max = 5) List<@NotBlank String> genres,
        @Nullable @Size(max = 10) List<@NotBlank String> imageKeys) {
}
