package com.findparty.api.dto.request.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DeleteAccountRequest(@NotBlank @Size(max = 72) String password) {

    @Override
    public String toString() {
        return "DeleteAccountRequest[***]";
    }
}
