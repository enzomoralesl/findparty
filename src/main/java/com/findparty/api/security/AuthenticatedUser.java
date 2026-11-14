package com.findparty.api.security;

import java.util.UUID;

import com.findparty.api.model.user.Role;

/** Principal extraído do access token (sem ir ao banco). */
public record AuthenticatedUser(UUID id, String username, Role role) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
