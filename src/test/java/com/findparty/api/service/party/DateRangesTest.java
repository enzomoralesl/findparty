package com.findparty.api.service.party;

import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DateRangesTest {

    private static final ZoneId SP = ZoneId.of("America/Sao_Paulo"); // UTC-3, sem horário de verão

    @Test
    void todayGoesFromNowToEndOfLocalDay() {
        Instant now = Instant.parse("2026-11-14T15:00:00Z"); // 12:00 em SP
        var r = DateRanges.today(now, SP);
        assertThat(r.from()).isEqualTo(now);
        assertThat(r.to()).isEqualTo(Instant.parse("2026-11-15T02:59:59Z")); // 23:59:59 em SP
    }

    @Test
    void weekendFromWednesdayIsUpcomingFridayToSunday() {
        Instant wednesday = Instant.parse("2026-11-11T15:00:00Z");
        var r = DateRanges.thisWeekend(wednesday, SP);
        assertThat(r.from()).isEqualTo(Instant.parse("2026-11-13T21:00:00Z")); // sex 18h SP
        assertThat(r.to()).isEqualTo(Instant.parse("2026-11-16T02:59:59Z"));   // dom 23:59:59 SP
    }

    @Test
    void weekendDuringSaturdayStartsNow() {
        Instant saturday = Instant.parse("2026-11-14T15:00:00Z");
        var r = DateRanges.thisWeekend(saturday, SP);
        assertThat(r.from()).isEqualTo(saturday);
        assertThat(r.to()).isEqualTo(Instant.parse("2026-11-16T02:59:59Z"));
    }

    @Test
    void weekendOnSundayEndsSameNight() {
        Instant sunday = Instant.parse("2026-11-15T20:00:00Z");
        var r = DateRanges.thisWeekend(sunday, SP);
        assertThat(r.from()).isEqualTo(sunday);
        assertThat(r.to()).isEqualTo(Instant.parse("2026-11-16T02:59:59Z"));
    }
}
