package com.findparty.api.security.ratelimit;

import java.time.Duration;

/** Limite: {@code capacity} requisições por {@code period}, por chave (IP ou usuário). */
public enum RateLimitPolicy {
    LOGIN(10, Duration.ofMinutes(1), false),
    REGISTER(10, Duration.ofHours(1), false),
    REFRESH(30, Duration.ofMinutes(1), false),
    /** Endpoints que disparam e-mail (esqueci a senha, reenvio da verificação, troca de e-mail). */
    ACCOUNT_MAIL(5, Duration.ofHours(1), true),
    PRESIGN(20, Duration.ofMinutes(1), true),
    REPORT(20, Duration.ofHours(1), true),
    WRITE(60, Duration.ofMinutes(1), true);

    private final int capacity;
    private final Duration period;
    private final boolean perUser;

    RateLimitPolicy(int capacity, Duration period, boolean perUser) {
        this.capacity = capacity;
        this.period = period;
        this.perUser = perUser;
    }

    public int capacity() {
        return capacity;
    }

    public Duration period() {
        return period;
    }

    public boolean perUser() {
        return perUser;
    }
}
