package com.findparty.api.dto.response.user;

import java.time.Instant;
import java.util.UUID;

import com.findparty.api.model.user.Role;
import org.jspecify.annotations.Nullable;

public record PublicProfileResponse(UUID id,
                                    String name,
                                    String username,
                                    String city,
                                    @Nullable String photoUrl,
                                    @Nullable String bio,
                                    boolean organizer,
                                    Instant memberSince,
                                    Counters counters,
                                    @Nullable Boolean followedByMe) {

    public record Counters(long followers, long following, long favorites, long ratings) {
    }

    public static PublicProfileResponse withRole(UUID id, String name, String username, String city,
                                                 @Nullable String photoUrl, @Nullable String bio, Role role,
                                                 Instant memberSince, Counters counters,
                                                 @Nullable Boolean followedByMe) {
        return new PublicProfileResponse(id, name, username, city, photoUrl, bio,
                role == Role.ORGANIZER || role == Role.ADMIN, memberSince, counters, followedByMe);
    }
}
