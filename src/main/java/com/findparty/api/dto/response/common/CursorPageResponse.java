package com.findparty.api.dto.response.common;

import java.util.List;

import org.jspecify.annotations.Nullable;

/** Página por cursor (feed). Envie {@code nextCursor} como {@code ?cursor=} para a próxima página. */
public record CursorPageResponse<T>(List<T> content, @Nullable String nextCursor, boolean hasNext) {
}
