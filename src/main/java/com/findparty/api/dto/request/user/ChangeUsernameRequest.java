package com.findparty.api.dto.request.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ChangeUsernameRequest(
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9._]{3,30}$",
                message = "deve ter de 3 a 30 caracteres: letras, números, ponto ou underline") String username) {
}
