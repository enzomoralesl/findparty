package com.findparty.api.scheduler;

import java.util.concurrent.TimeUnit;

import com.findparty.api.security.ratelimit.PostgresRateLimiter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Apaga janelas antigas de rate limit (só quando app.rate-limit.store=postgres). */
@Component
@ConditionalOnProperty(name = "app.rate-limit.store", havingValue = "postgres")
public class RateLimitCleanupScheduler {

    private final PostgresRateLimiter rateLimiter;

    public RateLimitCleanupScheduler(PostgresRateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    @Scheduled(fixedDelay = 30, initialDelay = 5, timeUnit = TimeUnit.MINUTES)
    public void purge() {
        rateLimiter.purgeExpired();
    }
}
