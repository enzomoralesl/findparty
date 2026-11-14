package com.findparty.api.dto.response.user;

import java.time.Instant;
import java.util.UUID;

import com.findparty.api.model.user.Role;

public record AdminUserResponse(Long internalId,
                                UUID id,
                                String username,
                                String name,
                                String email,
                                Role role,
                                boolean enabled,
                                Instant createdAt) {
}
