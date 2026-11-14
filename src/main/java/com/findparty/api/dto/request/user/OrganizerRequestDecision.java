package com.findparty.api.dto.request.user;

import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

public record OrganizerRequestDecision(@Nullable @Size(max = 500) String note) {
}
