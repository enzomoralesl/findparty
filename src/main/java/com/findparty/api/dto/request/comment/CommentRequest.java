package com.findparty.api.dto.request.comment;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

/** {@code parentId} presente = resposta (só 1 nível: o pai precisa ser um comentário de topo). */
public record CommentRequest(@NotBlank @Size(max = 1000) String text,
                             @Nullable UUID parentId) {
}
