package com.findparty.api.dto.request.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Token recebido por e-mail (verificação de conta ou confirmação de troca de e-mail). */
public record TokenRequest(@NotBlank @Size(max = 200) String token) {

    @Override
    public String toString() {
        return "TokenRequest[***]";
    }
}
