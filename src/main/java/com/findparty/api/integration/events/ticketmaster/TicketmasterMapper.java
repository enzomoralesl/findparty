package com.findparty.api.integration.events.ticketmaster;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import com.findparty.api.integration.events.ExternalEvent;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Classification;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Dates;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Event;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Image;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Named;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.PriceRange;
import com.findparty.api.integration.events.ticketmaster.TicketmasterDtos.Venue;
import org.jspecify.annotations.Nullable;

/** Converte um evento da Ticketmaster no {@link ExternalEvent} normalizado. Funções puras. */
public final class TicketmasterMapper {

    public static final String PROVIDER = "ticketmaster";
    /** A Discovery API nem sempre informa o término: assumimos 6h de duração. */
    static final Duration DEFAULT_DURATION = Duration.ofHours(6);
    /** Sem horário, só a data: assumimos 22h locais. */
    static final LocalTime DEFAULT_START_TIME = LocalTime.of(22, 0);
    static final int MAX_LINEUP = 30;

    private TicketmasterMapper() {
    }

    public sealed interface Result {
        record Mapped(ExternalEvent event) implements Result {
        }

        record Skipped(String externalId, String reason) implements Result {
        }
    }

    public static Result map(Event e, ZoneId fallbackZone) {
        if (e.name() == null || e.name().isBlank()) {
            return new Result.Skipped(e.id(), "sem nome");
        }
        Venue venue = firstVenue(e);
        if (venue == null || venue.location() == null) {
            return new Result.Skipped(e.id(), "sem local/coordenadas");
        }
        Double lat = parseDouble(venue.location().latitude());
        Double lng = parseDouble(venue.location().longitude());
        if (lat == null || lng == null || Math.abs(lat) > 90 || Math.abs(lng) > 180) {
            return new Result.Skipped(e.id(), "coordenadas inválidas");
        }
        String tz = e.dates() == null ? null : e.dates().timezone();
        ZoneId zone = zoneOr(tz, fallbackZone);

        Instant startsAt = e.dates() == null ? null : toInstant(e.dates().start(), zone, true);
        if (startsAt == null) {
            return new Result.Skipped(e.id(), "sem data de início");
        }
        Instant endsAt = e.dates() == null ? null : toInstant(e.dates().end(), zone, false);
        if (endsAt == null || !endsAt.isAfter(startsAt)) {
            endsAt = startsAt.plus(DEFAULT_DURATION);
        }

        PriceRange price = e.priceRanges() == null || e.priceRanges().isEmpty() ? null : e.priceRanges().getFirst();
        BigDecimal min = price == null ? null : price.min();
        BigDecimal max = price == null ? null : price.max();
        if (min != null && max != null && min.compareTo(max) > 0) {
            BigDecimal t = min;
            min = max;
            max = t;
        }

        String city = venue.city() != null && venue.city().name() != null ? venue.city().name() : "";
        if (city.isBlank()) {
            return new Result.Skipped(e.id(), "sem cidade");
        }

        return new Result.Mapped(new ExternalEvent(
                PROVIDER,
                e.id(),
                truncate(e.name().strip(), 150),
                description(e),
                startsAt,
                endsAt,
                zone.getId(),
                venue.id() == null || venue.id().isBlank() ? null : truncate(venue.id(), 100),
                truncate(venue.name() == null || venue.name().isBlank() ? "Local a confirmar" : venue.name().strip(), 150),
                venue.address() == null ? null : truncateNullable(venue.address().line1(), 300),
                truncate(city.strip(), 100),
                lat,
                lng,
                min,
                max,
                price == null || price.currency() == null ? null : price.currency().toUpperCase(Locale.ROOT),
                genreNames(e.classifications()),
                lineup(e),
                e.ageRestrictions() != null && Boolean.TRUE.equals(e.ageRestrictions().legalAgeEnforced()),
                e.url() != null && e.url().startsWith("https://") ? truncate(e.url(), 500) : null,
                bestImages(e.images()),
                status(e.dates())));
    }

    /** cancelled → CANCELLED; postponed → POSTPONED; onsale, offsale e rescheduled (com data nova) → ACTIVE. */
    static ExternalEvent.Status status(@Nullable Dates dates) {
        String code = dates == null || dates.status() == null ? null : dates.status().code();
        if (code == null) {
            return ExternalEvent.Status.ACTIVE;
        }
        return switch (code.toLowerCase(Locale.ROOT)) {
            case "cancelled", "canceled" -> ExternalEvent.Status.CANCELLED;
            case "postponed" -> ExternalEvent.Status.POSTPONED;
            default -> ExternalEvent.Status.ACTIVE;
        };
    }

    /** Nomes das atrações, sem repetição, na ordem em que o provedor as lista. */
    static List<String> lineup(Event e) {
        if (e.embedded() == null || e.embedded().attractions() == null) {
            return List.of();
        }
        return e.embedded().attractions().stream()
                .map(Named::name)
                .filter(Objects::nonNull)
                .map(String::strip)
                .filter(name -> !name.isEmpty())
                .map(name -> truncate(name, 100))
                .distinct()
                .limit(MAX_LINEUP)
                .toList();
    }

    static @Nullable Instant toInstant(TicketmasterDtos.@Nullable DateTimeInfo info, ZoneId zone, boolean useDefaultTime) {
        if (info == null) {
            return null;
        }
        if (info.dateTime() != null) {
            try {
                return Instant.parse(info.dateTime());
            } catch (DateTimeException ignored) {
                // cai para localDate/localTime
            }
        }
        if (info.localDate() == null) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(info.localDate());
            LocalTime time = info.localTime() != null ? LocalTime.parse(info.localTime())
                    : useDefaultTime ? DEFAULT_START_TIME : null;
            return time == null ? null : date.atTime(time).atZone(zone).toInstant();
        } catch (DateTimeException e) {
            return null;
        }
    }

    /** Nomes de gênero em minúsculas (subGenre e genre), sem "undefined". */
    static List<String> genreNames(@Nullable List<Classification> classifications) {
        if (classifications == null) {
            return List.of();
        }
        Set<String> names = new LinkedHashSet<>();
        for (Classification c : classifications) {
            for (Named n : new Named[]{c.subGenre(), c.genre()}) {
                if (n != null && n.name() != null && !"undefined".equalsIgnoreCase(n.name())) {
                    names.add(n.name().strip().toLowerCase(Locale.ROOT));
                }
            }
        }
        return new ArrayList<>(names);
    }

    /** Prefere imagens 16:9, maiores primeiro; no máximo 3. */
    static List<String> bestImages(@Nullable List<Image> images) {
        if (images == null) {
            return List.of();
        }
        return images.stream()
                .filter(i -> i.url() != null && i.url().startsWith("https://"))
                .sorted(Comparator.comparing((Image i) -> !"16_9".equals(i.ratio()))
                        .thenComparing((Image i) -> i.width() == null ? 0 : i.width(), Comparator.reverseOrder()))
                .map(Image::url)
                .filter(Objects::nonNull)
                .map(u -> truncate(u, 500))
                .distinct()
                .limit(3)
                .toList();
    }

    private static @Nullable String description(Event e) {
        String text = e.info() != null ? e.info() : e.pleaseNote();
        return text == null || text.isBlank() ? null : truncate(text.strip(), 5000);
    }

    private static @Nullable Venue firstVenue(Event e) {
        if (e.embedded() == null || e.embedded().venues() == null || e.embedded().venues().isEmpty()) {
            return null;
        }
        return e.embedded().venues().getFirst();
    }

    private static ZoneId zoneOr(@Nullable String tz, ZoneId fallback) {
        if (tz == null || tz.isBlank()) {
            return fallback;
        }
        try {
            return ZoneId.of(tz);
        } catch (DateTimeException e) {
            return fallback;
        }
    }

    private static @Nullable Double parseDouble(@Nullable String s) {
        if (s == null) {
            return null;
        }
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static @Nullable String truncateNullable(@Nullable String s, int max) {
        return s == null ? null : truncate(s, max);
    }
}
