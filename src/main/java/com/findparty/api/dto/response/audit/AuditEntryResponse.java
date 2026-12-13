package com.findparty.api.dto.response.audit;

import java.time.Instant;

import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.model.audit.ModerationActionType;
import org.jspecify.annotations.Nullable;

public record AuditEntryResponse(Long id,
                                 UserSummary actor,
                                 ModerationActionType action,
                                 String targetType,
                                 String targetId,
                                 @Nullable String details,
                                 Instant createdAt) {
}
