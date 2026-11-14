package com.findparty.api.service.sync;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import com.findparty.api.model.sync.SyncRunStatus;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

/**
 * Métricas Micrometer da importação (expostas em /actuator/prometheus):
 * <ul>
 *   <li>{@code findparty.sync.runs} (counter) — provider, status;</li>
 *   <li>{@code findparty.sync.duration} (timer) — provider, status;</li>
 *   <li>{@code findparty.sync.events} (counter) — provider, outcome = fetched|created|updated|skipped|failed;</li>
 *   <li>{@code findparty.sync.last.success} (gauge, epoch seconds) — provider; útil para alertar sync parado;</li>
 *   <li>{@code findparty.provider.requests} (counter) — provider, outcome = ok|retryable|auth|client|budget.</li>
 * </ul>
 */
@Component
public class SyncMetrics {

    private final MeterRegistry registry;
    private final Map<String, AtomicLong> lastSuccess = new ConcurrentHashMap<>();

    public SyncMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void recordRun(String provider, SyncRunStatus status, SyncRunService.Counters c, Duration duration) {
        String st = status.name().toLowerCase();
        registry.counter("findparty.sync.runs", "provider", provider, "status", st).increment();
        Timer.builder("findparty.sync.duration")
                .tag("provider", provider)
                .tag("status", st)
                .register(registry)
                .record(duration.isNegative() ? Duration.ZERO : duration);
        events(provider, "fetched", c.fetched());
        events(provider, "created", c.created());
        events(provider, "updated", c.updated());
        events(provider, "skipped", c.skipped());
        events(provider, "failed", c.failed());
        if (status == SyncRunStatus.SUCCESS || status == SyncRunStatus.PARTIAL) {
            lastSuccessGauge(provider).set(System.currentTimeMillis() / 1000);
        }
    }

    /** Chamado pelos adapters a cada requisição ao provedor. */
    public void providerRequest(String provider, String outcome) {
        registry.counter("findparty.provider.requests", "provider", provider, "outcome", outcome).increment();
    }

    private void events(String provider, String outcome, int amount) {
        if (amount > 0) {
            registry.counter("findparty.sync.events", "provider", provider, "outcome", outcome).increment(amount);
        }
    }

    private AtomicLong lastSuccessGauge(String provider) {
        return lastSuccess.computeIfAbsent(provider, p -> {
            AtomicLong value = new AtomicLong();
            Gauge.builder("findparty.sync.last.success", value, AtomicLong::get)
                    .tag("provider", p)
                    .baseUnit("seconds")
                    .register(registry);
            return value;
        });
    }
}
