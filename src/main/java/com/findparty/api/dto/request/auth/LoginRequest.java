package com.findparty.api.dto.request.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code login} aceita e-mail ou username. */
public record LoginRequest(@NotBlank @Size(max = 254) String login,
                           @NotBlank @Size(max = 72) String password) {

    @Override
    public String toString() {
        return "LoginRequest[login=" + login + ", password=***]";
    }
}
