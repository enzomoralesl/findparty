package com.findparty.api.security.ratelimit;

/**
 * Estratégia de rate limiting. {@code app.rate-limit.store}:
 * <ul>
 *   <li>{@code memory} ({@link InMemoryRateLimiter}): Bucket4j por instância — dev e instância única;</li>
 *   <li>{@code postgres} ({@link PostgresRateLimiter}): contadores compartilhados no banco — várias instâncias.</li>
 * </ul>
 */
public interface RateLimiter {

    Decision tryAcquire(RateLimitPolicy policy, String identity);

    record Decision(boolean allowed, long remaining, long retryAfterSeconds) {

        public static Decision allow(long remaining) {
            return new Decision(true, remaining, 0);
        }

        public static Decision deny(long retryAfterSeconds) {
            return new Decision(false, 0, Math.max(1, retryAfterSeconds));
        }
    }
}
