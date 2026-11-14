package com.findparty.api.dto.response.party;

import java.time.Instant;

import com.findparty.api.model.interaction.AttendanceStatus;
import org.jspecify.annotations.Nullable;

public record AttendanceResponse(PartySummaryResponse party,
                                 AttendanceStatus status,
                                 @Nullable Instant goingAt,
                                 @Nullable Instant attendedAt) {
}
