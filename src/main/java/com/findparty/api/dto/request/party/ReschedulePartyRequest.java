package com.findparty.api.dto.request.party;

import java.time.Instant;

import jakarta.validation.constraints.NotNull;

/** Nova data de uma festa adiada; ao remarcar, ela volta a ficar publicada. */
public record ReschedulePartyRequest(@NotNull Instant startsAt, @NotNull Instant endsAt) {
}
