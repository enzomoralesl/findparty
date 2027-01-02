package com.findparty.api.dto.request.party;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import com.findparty.api.model.party.AgeRating;
import com.findparty.api.model.party.PriceType;
import org.jspecify.annotations.Nullable;

/**
 * PATCH: campos nulos não são alterados. Latitude e longitude vêm juntas. Enviar {@code venueId} troca para
 * um local cadastrado; enviar {@code venueName}/{@code city}/coordenadas troca para um local avulso.
 * Para tornar a festa gratuita ou sem preço definido, envie {@code pricing} FREE ou UNKNOWN (os valores são
 * apagados). Com {@code pricing} PAID e um valor, os dois valores são substituídos: o que não vier é apagado;
 * um valor sem {@code pricing} mantém o outro. {@code ticketUrl} vazio apaga o link.
 */
public record PartyUpdateRequest(
        @Nullable @Size(min = 1, max = 150) String title,
        @Nullable @Size(max = 5000) String description,
        @Nullable Instant startsAt,
        @Nullable Instant endsAt,
        @Nullable @Size(max = 50) String timezone,
        @Nullable UUID venueId,
        @Nullable @Size(min = 1, max = 150) String venueName,
        @Nullable @Size(max = 300) String address,
        @Nullable @Size(min = 1, max = 100) String city,
        @Nullable @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @Nullable @DecimalMin("-180") @DecimalMax("180") Double longitude,
        @Nullable PriceType pricing,
        @Nullable @PositiveOrZero BigDecimal priceMin,
        @Nullable @PositiveOrZero BigDecimal priceMax,
        @Nullable @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @Nullable AgeRating ageRating,
        @Nullable @Size(max = 500) @Pattern(regexp = "^(https://.+)?$", message = "deve ser uma URL https") String ticketUrl,
        @Nullable @Size(min = 1, max = 5) List<@NotBlank String> genres,
        @Nullable @Size(max = 10) List<@NotBlank String> imageKeys,
        @Nullable @Size(max = 30) List<@NotBlank @Size(max = 100) String> lineup) {
}
