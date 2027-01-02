package com.findparty.api.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import com.findparty.api.config.AppProperties;
import com.findparty.api.exception.UnauthorizedException;
import com.findparty.api.model.party.AgeRating;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PriceType;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.security.AccountStatePolicy;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.BlockPolicy;
import com.findparty.api.security.ContentModerationPolicy;
import com.findparty.api.security.ContentVisibilityPolicy;
import com.findparty.api.security.OrganizerPolicy;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.util.GeoUtils;
import com.findparty.api.util.TextUtils;
import org.mockito.Mockito;

import static org.mockito.ArgumentMatchers.any;

/** Fábricas de objetos para testes unitários (entidades com id atribuído, sem banco). */
public final class TestFixtures {

    public static final Instant NOW = Instant.parse("2026-11-14T15:00:00Z");

    private TestFixtures() {
    }

    public static Clock fixedClock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

    /** Usuário com conta criada um ano antes de {@link #NOW}. */
    public static User user(long id, String username, Role role) {
        User u = new User("Nome " + username, username, username + "@test.dev", "hash", "São Paulo");
        u.setRole(role);
        u.assignIdForTesting(id);
        u.assignCreatedAtForTesting(NOW.minus(Duration.ofDays(365)));
        return u;
    }

    /** O principal que o JWT desse usuário produziria. */
    public static AuthenticatedUser principal(User user) {
        return new AuthenticatedUser(user.getPublicId(), user.getUsername(), user.getRole());
    }

    /**
     * CurrentUserService falso: resolve o principal para um dos usuários informados (pelo id público) e
     * rejeita os demais, como o verdadeiro faria com uma conta inexistente.
     */
    public static CurrentUserService currentUser(User... known) {
        CurrentUserService mock = Mockito.mock(CurrentUserService.class);
        Mockito.lenient().when(mock.optional(any())).thenAnswer(inv -> {
            AuthenticatedUser p = inv.getArgument(0);
            return find(p, known);
        });
        Mockito.lenient().when(mock.require(any())).thenAnswer(inv -> {
            AuthenticatedUser p = inv.getArgument(0);
            return find(p, known).orElseThrow(() -> new UnauthorizedException("unauthorized", "Autenticação necessária"));
        });
        return mock;
    }

    private static Optional<User> find(AuthenticatedUser principal, User... known) {
        if (principal == null) {
            return Optional.empty();
        }
        for (User u : known) {
            if (u.getPublicId().equals(principal.id())) {
                return Optional.of(u);
            }
        }
        return Optional.empty();
    }

    /** Festa manual, gratuita e publicada. */
    public static Party party(long id, User organizer, Instant startsAt, Duration duration) {
        Party p = Party.manual(organizer);
        p.assignIdForTesting(id);
        p.setTitle("Festa " + id);
        p.setStartsAt(startsAt);
        p.setEndsAt(startsAt.plus(duration));
        p.placeAt("Clube", null, "São Paulo", TextUtils.normalizeCity("São Paulo"), GeoUtils.point(-23.55, -46.63));
        p.setPrice(PriceType.FREE, null, null, "BRL");
        p.setAgeRating(AgeRating.DEZOITO);
        p.publish();
        return p;
    }

    /** Propriedades de teste: auto-ocultação com 3 denúncias; demais valores iguais aos padrões. */
    public static AppProperties props() {
        return props(18);
    }

    /** Como {@link #props()}, com outra idade mínima de cadastro ({@code app.signup.min-age}). */
    public static AppProperties props(int signupMinAge) {
        return new AppProperties(
                ZoneId.of("America/Sao_Paulo"),
                "http://localhost:8080",
                new AppProperties.Jwt("test-secret-test-secret-test-secret-123", "findparty-api",
                        Duration.ofMinutes(15), Duration.ofDays(30)),
                new AppProperties.Signup(signupMinAge),
                new AppProperties.Auth("2026-11", false, 5, Duration.ofMinutes(15), Duration.ofDays(30),
                        Duration.ofHours(48), Duration.ofHours(1), Duration.ofHours(24)),
                new AppProperties.Mail("log", "no-reply@test.dev", "http://localhost:3000", "findparty://"),
                new AppProperties.Cors(List.of("http://localhost:3000")),
                new AppProperties.RateLimit(false, "memory"),
                new AppProperties.Storage("local", "./target/test-uploads", "test-signing", Duration.ofMinutes(10),
                        new AppProperties.S3(null, "us-east-1", null, null, null, null), Duration.ofHours(24)),
                new AppProperties.Attendance(Duration.ofDays(30), Duration.ofDays(3), Duration.ofHours(24)),
                new AppProperties.Rating(Duration.ofDays(60), 3.5, 5),
                new AppProperties.BootstrapAdmin(null, "admin", null),
                new AppProperties.Sync(false, "0 0 */6 * * *", 2, 60, 3,
                        List.of(new AppProperties.City("São Paulo", -23.55, -46.63, 30)),
                        new AppProperties.Ticketmaster(false, "https://app.ticketmaster.com", null, "BR", 4, 4000)),
                new AppProperties.Reports(3, Duration.ofDays(7)));
    }

    // ---------------- políticas (security/) com repositórios simulados ----------------

    public static BlockPolicy blockPolicy(UserBlockRepository blocks) {
        return new BlockPolicy(blocks);
    }

    /** A ContentVisibilityPolicy real, sobre repositórios de bloqueio e de follows simulados. */
    public static ContentVisibilityPolicy visibility(UserBlockRepository blocks, FollowRepository follows) {
        return new ContentVisibilityPolicy(new BlockPolicy(blocks), follows, new AccountStatePolicy(),
                new OrganizerPolicy());
    }

    public static ContentModerationPolicy moderation() {
        return new ContentModerationPolicy(new OrganizerPolicy());
    }

    /** Conta banida por um ADMIN. */
    public static User banned(User user) {
        user.setEnabled(false);
        return user;
    }
}
