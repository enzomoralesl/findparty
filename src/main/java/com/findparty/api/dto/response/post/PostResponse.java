package com.findparty.api.dto.response.post;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.findparty.api.dto.response.common.MentionResponse;
import com.findparty.api.dto.response.user.UserSummary;
import org.jspecify.annotations.Nullable;

/**
 * {@code hiddenByBlock}: quem está vendo bloqueou o autor; o cliente mostra o post recolhido, como "conteúdo de
 * usuário bloqueado", e o expande a pedido. {@code mentions}: as menções válidas do texto (ver
 * {@link MentionResponse}).
 */
public record PostResponse(UUID id,
                           UserSummary author,
                           UUID partyId,
                           String partyTitle,
                           String text,
                           List<MentionResponse> mentions,
                           List<String> imageUrls,
                           int commentCount,
                           boolean hiddenByBlock,
                           Instant createdAt,
                           @Nullable Instant editedAt) {
}
