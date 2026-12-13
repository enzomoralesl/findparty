package com.findparty.api.dto.request.party;

import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

public record PostponePartyRequest(@Nullable @Size(max = 300) String reason) {
}
