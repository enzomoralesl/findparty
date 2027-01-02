package com.findparty.api.dto.response.user;

import java.time.Instant;
import java.util.UUID;

import com.findparty.api.model.user.Role;
import org.jspecify.annotations.Nullable;

/**
 * Perfil público. Em conta privada ({@code privateAccount = true}) estes dados continuam visíveis para todos,
 * mas as listas do perfil (posts, avaliações, seguidores, seguindo) só abrem para seguidores aprovados.
 * {@code followedByMe}, {@code followStatus} e {@code followsMe} (esta pessoa me segue) são nulos quando não há
 * usuário logado.
 */
public record PublicProfileResponse(UUID id,
                                    String name,
                                    String username,
                                    String city,
                                    @Nullable String photoUrl,
                                    @Nullable String bio,
                                    boolean organizer,
                                    boolean privateAccount,
                                    Instant memberSince,
                                    Counters counters,
                                    @Nullable Boolean followedByMe,
                                    @Nullable FollowStatus followStatus,
                                    @Nullable Boolean followsMe) {

    public record Counters(long followers, long following, long favorites, long ratings) {
    }

    public static PublicProfileResponse withRole(UUID id, String name, String username, String city,
                                                 @Nullable String photoUrl, @Nullable String bio, Role role,
                                                 boolean privateAccount, Instant memberSince, Counters counters,
                                                 @Nullable FollowStatus followStatus,
                                                 @Nullable Boolean followsMe) {
        return new PublicProfileResponse(id, name, username, city, photoUrl, bio,
                role == Role.ORGANIZER || role == Role.ADMIN, privateAccount, memberSince, counters,
                followStatus == null ? null : followStatus == FollowStatus.FOLLOWING, followStatus, followsMe);
    }
}
