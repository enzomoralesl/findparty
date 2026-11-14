package com.findparty.api.integration.events.ticketmaster;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import com.findparty.api.config.AppProperties;
import com.findparty.api.exception.ExternalProviderException;
import com.findparty.api.exception.ExternalProviderException.Kind;
import com.findparty.api.integration.events.EventProvider;
import com.findparty.api.integration.events.EventQuery;
import com.findparty.api.integration.events.ExternalEvent;
import com.findparty.api.integration.events.ProviderPage;
import com.findparty.api.service.sync.SyncMetrics;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Adapter da Ticketmaster Discovery API.
 * <ul>
 *   <li>Rate limit local (padrão 4 req/s, abaixo do limite de 5 req/s) e orçamento diário de chamadas.</li>
 *   <li>429/5xx/timeout → retry com backoff exponencial + jitter ({@code @Retryable} do Spring 7);
 *       {@code Retry-After} curto é respeitado antes de tentar de novo.</li>
 *   <li>401/403 → erro AUTH (aborta a execução).</li>
 * </ul>
 */
@Component
public class TicketmasterEventProvider implements EventProvider {

    private static final Logger log = LoggerFactory.getLogger(TicketmasterEventProvider.class);
    static final int PAGE_SIZE = 100;
    /** A Discovery API não pagina além de size * page >= 1000. */
    static final int MAX_DEEP_PAGING = 1000;

    private final TicketmasterClient client;
    private final AppProperties props;
    private final AppProperties.Ticketmaster config;
    private final Clock clock;
    private final SyncMetrics metrics;
    private final Bucket rateLimiter;
    private final AtomicInteger callsToday = new AtomicInteger();
    private volatile LocalDate budgetDay;

    public TicketmasterEventProvider(TicketmasterClient client, AppProperties props, SyncMetrics metrics, Clock clock) {
        this.client = client;
        this.props = props;
        this.metrics = metrics;
        this.config = props.sync().ticketmaster();
        this.clock = clock;
        int rps = Math.max(1, config.requestsPerSecond());
        this.rateLimiter = Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(rps).refillGreedy(rps, Duration.ofSeconds(1)).build())
                .build();
        this.budgetDay = LocalDate.now(clock);
    }

    @Override
    public String id() {
        return TicketmasterMapper.PROVIDER;
    }

    @Override
    public boolean isEnabled() {
        return config.enabled() && StringUtils.hasText(config.apiKey());
    }

    @Override
    @Retryable(includes = ExternalProviderException.Retryable.class, maxRetries = 3, delay = 1000,
            multiplier = 2, jitter = 250)
    public ProviderPage fetch(EventQuery query, int page) {
        if ((page + 1) * PAGE_SIZE > MAX_DEEP_PAGING) {
            return ProviderPage.empty();
        }
        consumeBudget();
        try {
            rateLimiter.asBlocking().consume(1);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ExternalProviderException(Kind.CLIENT, "Interrompido", null, e);
        }

        ResponseEntity<TicketmasterDtos.EventsResponse> response;
        try {
            response = client.searchEvents(
                    String.valueOf(config.apiKey()),
                    config.countryCode(),
                    String.format(Locale.ROOT, "%.5f,%.5f", query.latitude(), query.longitude()),
                    query.radiusKm(),
                    "km",
                    query.from().truncatedTo(ChronoUnit.SECONDS).toString(),
                    query.to().truncatedTo(ChronoUnit.SECONDS).toString(),
                    "music",
                    PAGE_SIZE,
                    page,
                    "date,asc",
                    "*");
        } catch (RestClientResponseException e) {
            ExternalProviderException translated = translate(e);
            metrics.providerRequest(id(), translated.getKind().name().toLowerCase(Locale.ROOT));
            throw translated;
        } catch (ResourceAccessException e) {
            metrics.providerRequest(id(), "retryable");
            throw new ExternalProviderException.Retryable("Falha de rede com a Ticketmaster: " + e.getMessage(), null, e);
        }

        metrics.providerRequest(id(), "ok");
        logQuota(response.getHeaders());
        var body = response.getBody();
        if (body == null || body.embedded() == null || body.embedded().events() == null) {
            return ProviderPage.empty();
        }
        List<ExternalEvent> events = new ArrayList<>();
        List<ProviderPage.Skipped> skipped = new ArrayList<>();
        for (TicketmasterDtos.Event e : body.embedded().events()) {
            switch (TicketmasterMapper.map(e, props.defaultTimezone())) {
                case TicketmasterMapper.Result.Mapped m -> events.add(m.event());
                case TicketmasterMapper.Result.Skipped s -> skipped.add(new ProviderPage.Skipped(s.externalId(), s.reason()));
            }
        }
        var info = body.page();
        boolean hasNext = info != null && info.number() + 1 < info.totalPages()
                && (info.number() + 2) * PAGE_SIZE <= MAX_DEEP_PAGING;
        return new ProviderPage(events, skipped, hasNext, info == null ? events.size() : info.totalElements());
    }

    private ExternalProviderException translate(RestClientResponseException e) {
        HttpStatusCode status = e.getStatusCode();
        if (status.value() == 401 || status.value() == 403) {
            return new ExternalProviderException(Kind.AUTH, "Ticketmaster recusou a chave de API (" + status.value() + ")", null, e);
        }
        if (status.value() == 429 || status.is5xxServerError()) {
            Duration retryAfter = parseRetryAfter(e.getResponseHeaders());
            if (retryAfter != null && retryAfter.compareTo(Duration.ofSeconds(10)) <= 0) {
                sleep(retryAfter);
            }
            return new ExternalProviderException.Retryable("Ticketmaster respondeu " + status.value(), retryAfter, e);
        }
        return new ExternalProviderException(Kind.CLIENT, "Ticketmaster respondeu " + status.value() + ": "
                + e.getResponseBodyAsString(), null, e);
    }

    private void consumeBudget() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        if (!today.equals(budgetDay)) {
            budgetDay = today;
            callsToday.set(0);
        }
        if (callsToday.incrementAndGet() > config.dailyBudget()) {
            metrics.providerRequest(id(), "budget");
            throw new ExternalProviderException(Kind.CLIENT, "Orçamento diário de chamadas à Ticketmaster esgotado", null, null);
        }
    }

    private void logQuota(HttpHeaders headers) {
        String available = headers.getFirst("Rate-Limit-Available");
        if (available != null) {
            log.debug("Ticketmaster: {} chamadas restantes na cota", available);
            try {
                if (Integer.parseInt(available) < 50) {
                    log.warn("Cota da Ticketmaster quase esgotada: {} restantes", available);
                }
            } catch (NumberFormatException ignored) {
                // header fora do padrão: ignora
            }
        }
    }

    private static @Nullable Duration parseRetryAfter(@Nullable HttpHeaders headers) {
        if (headers == null) {
            return null;
        }
        String value = headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (value == null) {
            return null;
        }
        try {
            return Duration.ofSeconds(Long.parseLong(value.trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void sleep(Duration d) {
        try {
            Thread.sleep(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
