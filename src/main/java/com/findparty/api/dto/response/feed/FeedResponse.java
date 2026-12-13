package com.findparty.api.dto.response.feed;

import java.util.List;

import com.findparty.api.dto.response.party.PartySummaryResponse;
import org.jspecify.annotations.Nullable;

/**
 * Página do feed. Envie {@code nextCursor} como {@code ?cursor=} para a próxima página. Quando a primeira
 * página vem vazia (o usuário ainda não segue ninguém ativo), {@code suggestions} traz festas em alta na
 * cidade dele para a tela não ficar em branco.
 */
public record FeedResponse(List<ActivityResponse> content,
                           @Nullable String nextCursor,
                           boolean hasNext,
                           List<PartySummaryResponse> suggestions) {
}
