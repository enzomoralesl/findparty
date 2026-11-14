package com.findparty.api.dto.response.rating;

import java.time.Instant;
import java.util.UUID;

import com.findparty.api.dto.response.user.UserSummary;
import org.jspecify.annotations.Nullable;

public record RatingResponse(Long id,
                             UserSummary user,
                             UUID partyId,
                             @Nullable String partyTitle,
                             int score,
                             @Nullable String text,
                             Instant createdAt,
                             Instant updatedAt) {
}
