package com.findparty.api.dto.request.rating;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

public record RatingRequest(@NotNull @Min(1) @Max(5) Integer score,
                            @Nullable @Size(max = 2000) String text) {
}
