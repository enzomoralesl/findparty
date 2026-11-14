package com.findparty.api.dto.response.feed;

import java.time.Instant;

import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.model.feed.ActivityType;

public record ActivityResponse(ActivityType type,
                               UserSummary actor,
                               PartySummaryResponse party,
                               Instant createdAt) {
}
