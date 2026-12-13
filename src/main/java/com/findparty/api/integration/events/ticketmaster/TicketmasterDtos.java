package com.findparty.api.integration.events.ticketmaster;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

/**
 * Subconjunto da resposta da Discovery API v2 (GET /discovery/v2/events.json) que usamos. Só o objeto
 * {@code page} usa tipos primitivos, porque a API sempre o envia completo; os demais campos são opcionais.
 */
public final class TicketmasterDtos {

    private TicketmasterDtos() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EventsResponse(@JsonProperty("_embedded") @Nullable Embedded embedded,
                                 @Nullable PageInfo page) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Embedded(@Nullable List<Event> events) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PageInfo(int size, long totalElements, int totalPages, int number) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Event(String id,
                        @Nullable String name,
                        @Nullable String url,
                        @Nullable String info,
                        @Nullable String pleaseNote,
                        @Nullable List<Image> images,
                        @Nullable Dates dates,
                        @Nullable List<Classification> classifications,
                        @Nullable List<PriceRange> priceRanges,
                        @Nullable AgeRestrictions ageRestrictions,
                        @JsonProperty("_embedded") @Nullable EventEmbedded embedded) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Image(@Nullable String url, @Nullable String ratio, @Nullable Integer width, @Nullable Integer height) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Dates(@Nullable DateTimeInfo start, @Nullable DateTimeInfo end, @Nullable String timezone,
                        @Nullable Status status) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DateTimeInfo(@Nullable String localDate, @Nullable String localTime, @Nullable String dateTime) {
    }

    /** {@code code}: onsale, offsale, cancelled, postponed ou rescheduled. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Status(@Nullable String code) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Classification(@Nullable Named segment, @Nullable Named genre, @Nullable Named subGenre) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Named(@Nullable String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PriceRange(@Nullable String type, @Nullable String currency, @Nullable BigDecimal min,
                             @Nullable BigDecimal max) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AgeRestrictions(@Nullable Boolean legalAgeEnforced) {
    }

    /** {@code attractions}: artistas e atrações do evento (o line-up). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EventEmbedded(@Nullable List<Venue> venues, @Nullable List<Named> attractions) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Venue(@Nullable String id, @Nullable String name, @Nullable AddressLine address,
                        @Nullable Named city, @Nullable Location location) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AddressLine(@Nullable String line1) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Location(@Nullable String latitude, @Nullable String longitude) {
    }
}
