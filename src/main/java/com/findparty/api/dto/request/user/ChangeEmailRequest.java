package com.findparty.api.dto.request.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A troca só vale depois de confirmada pelo link enviado ao novo endereço. */
public record ChangeEmailRequest(@NotBlank @Email @Size(max = 254) String newEmail,
                                 @NotBlank @Size(max = 72) String password) {

    @Override
    public String toString() {
        return "ChangeEmailRequest[newEmail=" + newEmail + ", password=***]";
    }
}
