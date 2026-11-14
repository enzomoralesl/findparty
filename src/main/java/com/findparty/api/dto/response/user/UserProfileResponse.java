package com.findparty.api.dto.response.user;

import java.time.Instant;
import java.util.UUID;

import com.findparty.api.model.user.Role;
import org.jspecify.annotations.Nullable;

/** Perfil do próprio usuário (inclui e-mail e papel). */
public record UserProfileResponse(UUID id,
                                  String name,
                                  String username,
                                  String email,
                                  String city,
                                  @Nullable String photoUrl,
                                  @Nullable String bio,
                                  Role role,
                                  Instant createdAt) {
}
