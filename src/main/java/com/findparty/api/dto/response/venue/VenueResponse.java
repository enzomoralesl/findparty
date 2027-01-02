package com.findparty.api.dto.response.venue;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * {@code followedByMe} e {@code canEdit} são nulos quando não há usuário logado e na busca de locais, que não
 * considera quem está vendo.
 */
public record VenueResponse(UUID id,
                            String name,
                            @Nullable String address,
                            String city,
                            double latitude,
                            double longitude,
                            @Nullable String description,
                            @Nullable String imageUrl,
                            int followerCount,
                            @Nullable Boolean followedByMe,
                            @Nullable Boolean canEdit) {
}
