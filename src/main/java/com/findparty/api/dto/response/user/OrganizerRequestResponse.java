package com.findparty.api.dto.response.user;

import java.time.Instant;

import com.findparty.api.model.user.OrganizerRequestStatus;
import org.jspecify.annotations.Nullable;

public record OrganizerRequestResponse(Long id,
                                       UserSummary user,
                                       String message,
                                       OrganizerRequestStatus status,
                                       @Nullable String decisionNote,
                                       Instant createdAt,
                                       @Nullable Instant decidedAt) {
}
