package com.findparty.api.dto.response.user;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** Visão resumida de um usuário em listas. {@code followedByMe} é nulo quando não há usuário logado. */
public record UserSummary(UUID id,
                          String username,
                          String name,
                          @Nullable String photoUrl,
                          @Nullable Boolean followedByMe) {
}
