package com.findparty.api.dto.request.rating;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Resposta pública do organizador a uma avaliação. */
public record RatingReplyRequest(@NotBlank @Size(max = 1000) String text) {
}
