package com.findparty.api.dto.response.rating;

import java.time.Instant;
import java.util.UUID;

import com.findparty.api.dto.response.user.UserSummary;
import org.jspecify.annotations.Nullable;

/**
 * {@code hiddenByBlock}: quem está vendo bloqueou o autor; o cliente mostra a avaliação recolhida, como
 * "conteúdo de usuário bloqueado", e a expande a pedido (ela continua valendo na média).
 */
public record RatingResponse(UUID id,
                             UserSummary user,
                             UUID partyId,
                             @Nullable String partyTitle,
                             int score,
                             @Nullable String text,
                             @Nullable OrganizerReply organizerReply,
                             boolean hiddenByBlock,
                             Instant createdAt,
                             Instant updatedAt) {

    /**
     * {@code outdated}: a avaliação foi editada depois da resposta; o cliente a exibe como "resposta à versão
     * anterior da avaliação". Editar a resposta limpa a marcação.
     */
    public record OrganizerReply(String text, Instant repliedAt, boolean outdated) {
    }
}
