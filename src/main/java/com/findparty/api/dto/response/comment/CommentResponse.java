package com.findparty.api.dto.response.comment;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.findparty.api.dto.response.user.UserSummary;
import org.jspecify.annotations.Nullable;

/**
 * Comentário. Removido: {@code deleted = true}, {@code text = "[removido]"} e {@code author = null}
 * (as respostas continuam visíveis). {@code replies} traz as primeiras respostas nas listagens de topo.
 */
public record CommentResponse(UUID id,
                              @Nullable UserSummary author,
                              String text,
                              boolean deleted,
                              @Nullable UUID parentId,
                              int replyCount,
                              List<CommentResponse> replies,
                              Instant createdAt,
                              @Nullable Instant editedAt) {
}
