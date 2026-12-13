package com.findparty.api.service.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import com.findparty.api.exception.BadRequestException;
import com.findparty.api.model.user.User;
import com.findparty.api.model.user.UserToken;
import com.findparty.api.model.user.UserTokenType;
import com.findparty.api.repository.user.UserTokenRepository;
import com.findparty.api.util.Tokens;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tokens de uso único enviados por e-mail. O valor só existe no e-mail; o banco guarda o hash SHA-256.
 * Pedir um token novo invalida os anteriores do mesmo tipo.
 */
@Service
public class UserTokenService {

    private final UserTokenRepository tokens;
    private final Clock clock;

    public UserTokenService(UserTokenRepository tokens, Clock clock) {
        this.tokens = tokens;
        this.clock = clock;
    }

    /** Retorna o valor a enviar por e-mail. */
    @Transactional
    public String issue(User user, UserTokenType type, @Nullable String payload, Duration ttl) {
        tokens.deleteUnused(user.getId(), type);
        String raw = Tokens.randomUrlSafe();
        tokens.save(new UserToken(user, type, Tokens.sha256Hex(raw), payload, clock.instant().plus(ttl)));
        return raw;
    }

    /** Valida e marca o token como usado. Token inexistente, de outro tipo, usado ou expirado → 400. */
    @Transactional
    public UserToken consume(String raw, UserTokenType type) {
        Instant now = clock.instant();
        UserToken token = tokens.findByHashForUpdate(Tokens.sha256Hex(raw))
                .filter(t -> t.getType() == type && t.isUsable(now))
                .orElseThrow(() -> new BadRequestException("invalid-token", "Link inválido ou expirado"));
        token.markUsed(now);
        return token;
    }

    @Transactional
    public int deleteExpired() {
        return tokens.deleteExpiredBefore(clock.instant());
    }
}
