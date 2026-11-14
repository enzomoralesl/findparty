package com.findparty.api.security.ratelimit;

import java.time.Instant;

import com.findparty.api.repository.ratelimit.RateLimitRepository;
import org.junit.jupiter.api.Test;

import static com.findparty.api.support.TestFixtures.fixedClock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PostgresRateLimiterTest {

    private final RateLimitRepository repository = mock(RateLimitRepository.class);
    // relógio fixo em 2026-11-14T15:00:00Z (início exato de uma janela de 1 min)
    private final PostgresRateLimiter limiter = new PostgresRateLimiter(repository, fixedClock());

    @Test
    void allowsUpToCapacityInsideWindow() {
        when(repository.hit(eq("LOGIN:ip:1.2.3.4"), eq(Instant.parse("2026-11-14T15:00:00Z")))).thenReturn(10);

        var decision = limiter.tryAcquire(RateLimitPolicy.LOGIN, "ip:1.2.3.4");

        assertThat(decision.allowed()).isTrue();
        assertThat(decision.remaining()).isZero();
    }

    @Test
    void deniesAboveCapacityWithRetryAfterUntilWindowEnd() {
        when(repository.hit(anyString(), any())).thenReturn(11);

        var decision = limiter.tryAcquire(RateLimitPolicy.LOGIN, "ip:1.2.3.4");

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.retryAfterSeconds()).isEqualTo(60);
    }

    @Test
    void failsOpenWhenDatabaseIsUnavailable() {
        when(repository.hit(anyString(), any())).thenThrow(new IllegalStateException("db down"));

        assertThat(limiter.tryAcquire(RateLimitPolicy.WRITE, "u:x").allowed()).isTrue();
    }
}
