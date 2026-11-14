package com.findparty.api.service.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import com.findparty.api.config.AppProperties;
import com.findparty.api.exception.UnauthorizedException;
import com.findparty.api.model.user.RefreshToken;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.user.RefreshTokenRepository;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Refresh tokens opacos com rotação. Cada uso revoga o token atual e emite outro da mesma família.
 * Reapresentar um token já revogado indica roubo: a família inteira é revogada.
 */
@Service
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository tokens;
    private final AppProperties props;
    private final Clock clock;

    public RefreshTokenService(RefreshTokenRepository tokens, AppProperties props, Clock clock) {
        this.tokens = tokens;
        this.props = props;
        this.clock = clock;
    }

    /** Novo login: nova família. */
    @Transactional
    public IssuedRefreshToken issueNew(User user, @Nullable String userAgent, @Nullable String ip) {
        return issue(user, UUID.randomUUID(), userAgent, ip).issued();
    }

    /** Valida, revoga e substitui o token. Retorna o usuário e o novo token. */
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public Rotation rotate(String rawToken, @Nullable String userAgent, @Nullable String ip) {
        Instant now = clock.instant();
        RefreshToken current = tokens.findByHashForUpdate(hash(rawToken))
                .orElseThrow(RefreshTokenService::invalid);

        if (current.isRevoked()) {
            int revoked = tokens.revokeFamily(current.getFamilyId(), now);
            log.warn("Reuso de refresh token revogado detectado; família {} revogada ({} tokens)",
                    current.getFamilyId(), revoked);
            throw invalid();
        }
        if (current.isExpired(now)) {
            throw invalid();
        }
        User user = current.getUser();
        if (!user.isActive()) {
            tokens.revokeFamily(current.getFamilyId(), now);
            throw invalid();
        }
        Created next = issue(user, current.getFamilyId(), userAgent, ip);
        current.revoke(now, next.entity());
        return new Rotation(user, next.issued());
    }

    /** Logout: revoga o token informado (se for do usuário). Idempotente. */
    @Transactional
    public void revoke(String rawToken, Long userId) {
        tokens.findByTokenHash(hash(rawToken))
                .filter(t -> t.getUser().getId().equals(userId))
                .filter(t -> !t.isRevoked())
                .ifPresent(t -> tokens.revokeFamily(t.getFamilyId(), clock.instant()));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void revokeAll(Long userId) {
        tokens.revokeAllForUser(userId, clock.instant());
    }

    @Transactional
    public int deleteExpired() {
        return tokens.deleteExpiredBefore(clock.instant());
    }

    private Created issue(User user, UUID familyId, @Nullable String userAgent, @Nullable String ip) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = clock.instant().plus(props.jwt().refreshTokenTtl());
        RefreshToken entity = tokens.save(new RefreshToken(user, hash(raw), familyId, expiresAt,
                truncate(userAgent, 300), truncate(ip, 64)));
        return new Created(entity, new IssuedRefreshToken(raw, props.jwt().refreshTokenTtl().toSeconds()));
    }

    static String hash(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static @Nullable String truncate(@Nullable String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    private static UnauthorizedException invalid() {
        return new UnauthorizedException("invalid-refresh-token", "Refresh token inválido ou expirado");
    }

    private record Created(RefreshToken entity, IssuedRefreshToken issued) {
    }

    public record IssuedRefreshToken(String value, long expiresInSeconds) {
    }

    public record Rotation(User user, IssuedRefreshToken refreshToken) {
    }
}
