package com.findparty.api.dto.response.party;

import java.time.Instant;
import java.util.UUID;

import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.model.party.PartyClaimStatus;
import org.jspecify.annotations.Nullable;

public record PartyClaimResponse(Long id,
                                 UUID partyId,
                                 String partyTitle,
                                 UserSummary claimant,
                                 String message,
                                 PartyClaimStatus status,
                                 @Nullable String decisionNote,
                                 Instant createdAt,
                                 @Nullable Instant decidedAt) {
}
