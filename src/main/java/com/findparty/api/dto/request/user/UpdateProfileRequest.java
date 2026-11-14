package com.findparty.api.dto.request.user;

import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

/** PATCH: campos nulos são ignorados. Para remover bio/foto, envie string vazia. */
public record UpdateProfileRequest(
        @Nullable @Size(min = 1, max = 100) String name,
        @Nullable @Size(min = 1, max = 100) String city,
        @Nullable @Size(max = 500) String bio,
        @Nullable @Size(max = 300) String photoKey) {
}
