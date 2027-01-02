package com.findparty.api.dto.response.comment;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.findparty.api.dto.response.common.MentionResponse;
import com.findparty.api.dto.response.user.UserSummary;
import org.jspecify.annotations.Nullable;

/**
 * Comentário. Removido: {@code deleted = true}, {@code text = "[removido]"} e {@code author = null}
 * (as respostas continuam visíveis). {@code replies} traz as primeiras respostas nas listagens de topo.
 * {@code hiddenByBlock}: quem está vendo bloqueou o autor; o cliente mostra o item recolhido, como "conteúdo
 * de usuário bloqueado", e o expande a pedido. {@code mentions}: as menções válidas do texto (ver
 * {@link MentionResponse}); vazia em comentário removido. {@code partyId}: a festa da conversa; {@code postId} só
 * vem em comentário de post.
 */
public record CommentResponse(UUID id,
                              UUID partyId,
                              @Nullable UUID postId,
                              @Nullable UserSummary author,
                              String text,
                              List<MentionResponse> mentions,
                              boolean deleted,
                              boolean hiddenByBlock,
                              @Nullable UUID parentId,
                              int replyCount,
                              List<CommentResponse> replies,
                              Instant createdAt,
                              @Nullable Instant editedAt) {
}
