package com.findparty.api.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import com.findparty.api.config.AppProperties;
import com.findparty.api.model.party.AgeRating;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.util.GeoUtils;
import com.findparty.api.util.TextUtils;

/** Fábricas de objetos para testes unitários (entidades com id atribuído, sem banco). */
public final class TestFixtures {

    public static final Instant NOW = Instant.parse("2026-11-14T15:00:00Z");

    private TestFixtures() {
    }

    public static Clock fixedClock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

    public static User user(long id, String username, Role role) {
        User u = new User("Nome " + username, username, username + "@test.dev", "hash", "São Paulo");
        u.setRole(role);
        u.assignIdForTesting(id);
        return u;
    }

    public static Party party(long id, User organizer, Instant startsAt, Duration duration) {
        Party p = Party.manual(organizer);
        p.assignIdForTesting(id);
        p.setTitle("Festa " + id);
        p.setStartsAt(startsAt);
        p.setEndsAt(startsAt.plus(duration));
        p.setVenueName("Clube");
        p.setCity("São Paulo", TextUtils.normalizeCity("São Paulo"));
        p.setLocation(GeoUtils.point(-23.55, -46.63));
        p.setAgeRating(AgeRating.DEZOITO);
        p.publish();
        return p;
    }

    public static AppProperties props() {
        return new AppProperties(
                ZoneId.of("America/Sao_Paulo"),
                "http://localhost:8080",
                new AppProperties.Jwt("test-secret-test-secret-test-secret-123", "findparty-api",
                        Duration.ofMinutes(15), Duration.ofDays(30)),
                new AppProperties.Cors(List.of("http://localhost:3000")),
                new AppProperties.RateLimit(false, "memory"),
                new AppProperties.Storage("local", "./target/test-uploads", "test-signing", Duration.ofMinutes(10),
                        new AppProperties.S3(null, "us-east-1", null, null, null, null), Duration.ofHours(24)),
                new AppProperties.Attendance(Duration.ofDays(30)),
                new AppProperties.BootstrapAdmin(null, "admin", null),
                new AppProperties.Sync(false, 2, 60, List.of(new AppProperties.City("São Paulo", -23.55, -46.63, 30)),
                        new AppProperties.Ticketmaster(false, "https://app.ticketmaster.com", null, "BR", 4, 4000)),
                new AppProperties.Reports(3));
    }
}
