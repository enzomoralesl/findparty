package com.findparty.api.dto.request.party;

import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

public record CancelPartyRequest(@Nullable @Size(max = 300) String reason) {
}
