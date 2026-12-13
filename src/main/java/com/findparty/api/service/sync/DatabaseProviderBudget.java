package com.findparty.api.service.sync;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;

import com.findparty.api.integration.events.ProviderBudget;
import com.findparty.api.repository.sync.ProviderUsageRepository;
import org.springframework.stereotype.Component;

/** Orçamento diário contado na tabela provider_daily_usage (um UPSERT atômico por chamada). */
@Component
public class DatabaseProviderBudget implements ProviderBudget {

    private final ProviderUsageRepository usage;
    private final Clock clock;

    public DatabaseProviderBudget(ProviderUsageRepository usage, Clock clock) {
        this.usage = usage;
        this.clock = clock;
    }

    @Override
    public boolean tryConsume(String provider, int dailyLimit) {
        return usage.increment(provider, LocalDate.now(clock.withZone(ZoneOffset.UTC))) <= dailyLimit;
    }
}
