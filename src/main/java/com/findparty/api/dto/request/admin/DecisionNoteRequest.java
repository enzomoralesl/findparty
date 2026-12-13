package com.findparty.api.dto.request.admin;

import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

/** Observação opcional de uma decisão de moderação (aprovar ou rejeitar). */
public record DecisionNoteRequest(@Nullable @Size(max = 500) String note) {
}
