package com.findparty.api.dto.request.venue;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

/** PATCH: campos nulos não são alterados. Latitude e longitude vêm juntas. String vazia apaga texto opcional. */
public record VenueUpdateRequest(
        @Nullable @Size(min = 1, max = 150) String name,
        @Nullable @Size(max = 300) String address,
        @Nullable @Size(min = 1, max = 100) String city,
        @Nullable @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @Nullable @DecimalMin("-180") @DecimalMax("180") Double longitude,
        @Nullable @Size(max = 2000) String description,
        @Nullable @Size(max = 300) String imageKey) {
}
