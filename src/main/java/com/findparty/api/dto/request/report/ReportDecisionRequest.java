package com.findparty.api.dto.request.report;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

/**
 * Decisão do moderador, aplicada a todas as denúncias abertas do mesmo alvo.
 * REMOVE_CONTENT: remove o comentário/post (ou cancela a festa publicada). DISMISS: denúncias improcedentes;
 * conteúdo ocultado automaticamente volta a aparecer.
 */
public record ReportDecisionRequest(@NotNull Action action, @Nullable @Size(max = 500) String note) {

    public enum Action {
        REMOVE_CONTENT, DISMISS
    }
}
