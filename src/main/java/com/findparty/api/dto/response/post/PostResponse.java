package com.findparty.api.dto.response.post;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.findparty.api.dto.response.user.UserSummary;
import org.jspecify.annotations.Nullable;

public record PostResponse(UUID id,
                           UserSummary author,
                           UUID partyId,
                           String partyTitle,
                           String text,
                           List<String> imageUrls,
                           int commentCount,
                           Instant createdAt,
                           @Nullable Instant editedAt) {
}
