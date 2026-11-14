package com.findparty.api.dto.request.admin;

import jakarta.validation.constraints.NotNull;

import com.findparty.api.model.user.Role;

public record RoleChangeRequest(@NotNull Role role) {
}
