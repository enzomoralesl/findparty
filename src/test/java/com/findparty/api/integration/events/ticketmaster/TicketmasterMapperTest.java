package com.findparty.api.integration.events.ticketmaster;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import com.findparty.api.integration.events.ExternalEvent;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.AddressLine;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.AgeRestrictions;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Classification;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.DateTimeInfo;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Dates;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Event;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.EventEmbedded;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Image;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Location;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Named;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.PriceRange;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Status;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Venue;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TicketmasterMapperTest {

    private static final ZoneId SP = ZoneId.of("America/Sao_Paulo");

    private static Event event(Dates dates, Venue venue) {
        return new Event("tm-1", "Rave na Fábrica", "https://ticketmaster.com.br/e/1", "Info", null,
                List.of(new Image("https://img/small.jpg", "4_3", 300, 200),
                        new Image("https://img/big.jpg", "16_9", 2048, 1152)),
                dates,
                List.of(new Classification(new Named("Music"), new Named("Dance/Electronic"), new Named("Techno"))),
                List.of(new PriceRange("standard", "brl", new BigDecimal("150"), new BigDecimal("80"))),
                new AgeRestrictions(true),
                new EventEmbedded(List.of(venue)));
    }

    private static Venue venue() {
        return new Venue("Fábrica", new AddressLine("Rua X, 100"), new Named("São Paulo"),
                new Location("-23.5505", "-46.6333"));
    }

    @Test
    void mapsAllFieldsAndDefaultsEndToSixHours() {
        Dates dates = new Dates(new DateTimeInfo("2026-11-20", "23:00:00", "2026-11-21T02:00:00Z"), null,
                "America/Sao_Paulo", new Status("onsale"));

        var result = TicketmasterMapper.map(event(dates, venue()), SP);

        assertThat(result).isInstanceOf(TicketmasterMapper.Result.Mapped.class);
        ExternalEvent e = ((TicketmasterMapper.Result.Mapped) result).event();
        assertThat(e.externalId()).isEqualTo("tm-1");
        assertThat(e.startsAt()).isEqualTo(Instant.parse("2026-11-21T02:00:00Z"));
        assertThat(e.endsAt()).isEqualTo(Instant.parse("2026-11-21T08:00:00Z"));
        assertThat(e.latitude()).isEqualTo(-23.5505);
        assertThat(e.priceMin()).isEqualByComparingTo("80");   // min/max invertidos são corrigidos
        assertThat(e.priceMax()).isEqualByComparingTo("150");
        assertThat(e.currency()).isEqualTo("BRL");
        assertThat(e.genreNames()).containsExactly("techno", "dance/electronic");
        assertThat(e.imageUrls().getFirst()).isEqualTo("https://img/big.jpg");
        assertThat(e.adultsOnly()).isTrue();
        assertThat(e.cancelled()).isFalse();
    }

    @Test
    void usesLocalDateAndDefaultTimeWhenNoDateTime() {
        Dates dates = new Dates(new DateTimeInfo("2026-11-20", null, null), null, null, null);
        var result = TicketmasterMapper.map(event(dates, venue()), SP);
        ExternalEvent e = ((TicketmasterMapper.Result.Mapped) result).event();
        assertThat(e.startsAt()).isEqualTo(Instant.parse("2026-11-21T01:00:00Z")); // 22h em SP
    }

    @Test
    void skipsEventWithoutCoordinates() {
        Dates dates = new Dates(new DateTimeInfo(null, null, "2026-11-21T02:00:00Z"), null, null, null);
        Venue noLocation = new Venue("Fábrica", null, new Named("São Paulo"), null);
        var result = TicketmasterMapper.map(event(dates, noLocation), SP);
        assertThat(result).isInstanceOf(TicketmasterMapper.Result.Skipped.class);
    }

    @Test
    void flagsCancelledEvents() {
        Dates dates = new Dates(new DateTimeInfo(null, null, "2026-11-21T02:00:00Z"), null, null, new Status("cancelled"));
        ExternalEvent e = ((TicketmasterMapper.Result.Mapped) TicketmasterMapper.map(event(dates, venue()), SP)).event();
        assertThat(e.cancelled()).isTrue();
    }
}
