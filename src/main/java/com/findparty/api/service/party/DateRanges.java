package com.findparty.api.service.party;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;

/** Cálculo de "hoje" e "este fim de semana" no fuso da cidade. Funções puras (testáveis). */
public final class DateRanges {

    /** Fim de semana: sexta 18h até domingo 23:59:59. */
    static final LocalTime WEEKEND_START = LocalTime.of(18, 0);

    private DateRanges() {
    }

    public record Range(Instant from, Instant to) {
    }

    /** De agora até o fim do dia local (festas que ainda não terminaram e começam hoje). */
    public static Range today(Instant now, ZoneId zone) {
        ZonedDateTime local = now.atZone(zone);
        Instant endOfDay = local.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().minusSeconds(1);
        return new Range(now, endOfDay);
    }

    /**
     * Seg–qui: o próximo fim de semana. Sex (antes das 18h) também. Durante o fim de semana: de agora até
     * domingo 23:59:59.
     */
    public static Range thisWeekend(Instant now, ZoneId zone) {
        ZonedDateTime local = now.atZone(zone);
        LocalDate date = local.toLocalDate();
        DayOfWeek dow = date.getDayOfWeek();
        LocalDate friday = switch (dow) {
            case SATURDAY -> date.minusDays(1);
            case SUNDAY -> date.minusDays(2);
            default -> date.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY));
        };
        Instant start = friday.atTime(WEEKEND_START).atZone(zone).toInstant();
        Instant end = friday.plusDays(3).atStartOfDay(zone).toInstant().minusSeconds(1);
        return new Range(now.isAfter(start) ? now : start, end);
    }
}
