package com.findparty.api.dto.request.party;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import com.findparty.api.model.party.AgeRating;
import org.jspecify.annotations.Nullable;

public record PartyCreateRequest(
        @NotBlank @Size(max = 150) String title,
        @Nullable @Size(max = 5000) String description,
        @NotNull Instant startsAt,
        @NotNull Instant endsAt,
        @Nullable @Size(max = 50) String timezone,
        @NotBlank @Size(max = 150) String venueName,
        @Nullable @Size(max = 300) String address,
        @NotBlank @Size(max = 100) String city,
        @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude,
        @Nullable @PositiveOrZero BigDecimal priceMin,
        @Nullable @PositiveOrZero BigDecimal priceMax,
        @Nullable @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @NotNull AgeRating ageRating,
        @Nullable @Size(max = 500) @Pattern(regexp = "^https://.+", message = "deve ser uma URL https") String ticketUrl,
        @NotNull @Size(min = 1, max = 5) List<@NotBlank String> genres,
        @Nullable @Size(max = 10) List<@NotBlank String> imageKeys,
        @Nullable Boolean publish) {
}
