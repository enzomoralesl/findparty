package com.findparty.api.dto.request.auth;

import java.time.LocalDate;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.jspecify.annotations.Nullable;

/** A idade mínima ({@code app.signup.min-age}) é conferida no service a partir de {@code birthDate}. */
public record RegisterRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9._]{3,30}$",
                message = "deve ter de 3 a 30 caracteres: letras, números, ponto ou underline") String username,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(min = 8, max = 72) String password,
        @NotBlank @Size(max = 100) String city,
        @Nullable @Size(max = 500) String bio,
        @NotNull @Past LocalDate birthDate,
        @NotNull @AssertTrue(message = "é preciso aceitar os termos de uso") Boolean acceptTerms) {

    @Override
    public String toString() {
        return "RegisterRequest[username=" + username + ", email=" + email + ", password=***]";
    }
}
