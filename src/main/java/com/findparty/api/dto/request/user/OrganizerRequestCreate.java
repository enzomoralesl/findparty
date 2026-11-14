package com.findparty.api.dto.request.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Pedido para virar ORGANIZER: conte quem você é, que festas organiza, links etc. */
public record OrganizerRequestCreate(@NotBlank @Size(min = 20, max = 1000) String message) {
}
