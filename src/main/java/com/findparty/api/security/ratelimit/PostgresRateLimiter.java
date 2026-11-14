package com.findparty.api.security.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import com.findparty.api.repository.ratelimit.RateLimitRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Rate limiting compartilhado entre instâncias: contador por janela fixa no Postgres, incrementado com um
 * único UPSERT atômico ({@code INSERT ... ON CONFLICT DO UPDATE ... RETURNING}). Custa um round-trip por
 * requisição limitada (só escritas e autenticação). Em caso de erro no banco, libera a requisição
 * (fail-open): o rate limit não pode derrubar a API.
 */
@Component
@ConditionalOnProperty(name = "app.rate-limit.store", havingValue = "postgres")
public class PostgresRateLimiter implements RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(PostgresRateLimiter.class);
    /** Janelas mais velhas que isso são apagadas pela limpeza periódica (maior período de política = 1h). */
    static final Duration RETENTION = Duration.ofHours(2);

    private final RateLimitRepository repository;
    private final Clock clock;

    public PostgresRateLimiter(RateLimitRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public Decision tryAcquire(RateLimitPolicy policy, String identity) {
        Instant now = clock.instant();
        long periodSeconds = policy.period().toSeconds();
        long windowStartEpoch = (now.getEpochSecond() / periodSeconds) * periodSeconds;
        Instant windowStart = Instant.ofEpochSecond(windowStartEpoch);
        try {
            int hits = repository.hit(policy.name() + ":" + identity, windowStart);
            if (hits <= policy.capacity()) {
                return Decision.allow(policy.capacity() - hits);
            }
            return Decision.deny(windowStartEpoch + periodSeconds - now.getEpochSecond());
        } catch (RuntimeException e) {
            log.warn("Rate limit indisponível ({}); liberando a requisição", e.getMessage());
            return Decision.allow(policy.capacity());
        }
    }

    public int purgeExpired() {
        return repository.deleteWindowsBefore(clock.instant().minus(RETENTION));
    }
}
