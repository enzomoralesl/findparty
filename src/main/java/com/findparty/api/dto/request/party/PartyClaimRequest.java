package com.findparty.api.dto.request.party;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Explique por que a festa importada é sua (site oficial, perfil do evento, contato). */
public record PartyClaimRequest(@NotBlank @Size(min = 20, max = 1000) String message) {
}
