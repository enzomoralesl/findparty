package com.findparty.api.dto.response.party;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.findparty.api.model.party.PartyOrigin;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.party.PriceType;
import org.jspecify.annotations.Nullable;

/** Card de festa em listas e buscas. {@code timezone}: fuso da festa, no qual as datas devem ser mostradas. {@code distanceKm} só vem quando a busca tem coordenada. */
public record PartySummaryResponse(UUID id,
                                   String title,
                                   Instant startsAt,
                                   Instant endsAt,
                                   String timezone,
                                   String venueName,
                                   String city,
                                   double latitude,
                                   double longitude,
                                   @Nullable String coverImageUrl,
                                   PriceType pricing,
                                   @Nullable BigDecimal priceMin,
                                   @Nullable BigDecimal priceMax,
                                   String currency,
                                   boolean free,
                                   List<GenreResponse> genres,
                                   PartyStatus status,
                                   PartyOrigin origin,
                                   int likeCount,
                                   int favoriteCount,
                                   int goingCount,
                                   @Nullable Double ratingAverage,
                                   int ratingCount,
                                   @Nullable Double distanceKm) {
}
