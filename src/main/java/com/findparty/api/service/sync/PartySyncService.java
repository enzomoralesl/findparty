package com.findparty.api.service.sync;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.request.admin.SyncTriggerRequest;
import com.findparty.api.dto.response.sync.SyncRunResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.ExternalProviderException;
import com.findparty.api.integration.events.EventProvider;
import com.findparty.api.integration.events.EventQuery;
import com.findparty.api.integration.events.ExternalEvent;
import com.findparty.api.integration.events.ProviderPage;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.sync.SyncRun;
import com.findparty.api.model.sync.SyncRunStatus;
import com.findparty.api.model.sync.SyncTrigger;
import com.findparty.api.model.user.User;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.util.TextUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

/**
 * Orquestra a sincronização: para cada provedor habilitado e cada cidade configurada, busca páginas de
 * eventos e faz upsert. Uma falha de evento não interrompe a cidade; uma falha de cidade não interrompe a
 * execução; erro de credencial aborta.
 */
@Service
public class PartySyncService {

    private static final Logger log = LoggerFactory.getLogger(PartySyncService.class);

    private final List<EventProvider> providers;
    private final SyncRunService runs;
    private final PartyUpsertService upserts;
    private final SyncJobRunner jobRunner;
    private final SyncMetrics metrics;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final AppProperties props;
    private final Clock clock;

    public PartySyncService(List<EventProvider> providers, SyncRunService runs, PartyUpsertService upserts,
                            SyncJobRunner jobRunner, SyncMetrics metrics, CurrentUserService currentUser,
                            AuditService audit, AppProperties props, Clock clock) {
        this.providers = providers;
        this.runs = runs;
        this.upserts = upserts;
        this.jobRunner = jobRunner;
        this.metrics = metrics;
        this.currentUser = currentUser;
        this.audit = audit;
        this.props = props;
        this.clock = clock;
    }

    /** Disparo manual (ADMIN): cria as execuções e roda em background. */
    public List<SyncRunResponse> trigger(AuthenticatedUser principal, SyncTriggerRequest req) {
        User admin = currentUser.require(principal);
        List<EventProvider> selected = providers.stream()
                .filter(EventProvider::isEnabled)
                .filter(p -> req.provider() == null || p.id().equals(req.provider()))
                .toList();
        if (selected.isEmpty()) {
            throw new BadRequestException("no-provider", "Nenhum provedor habilitado"
                    + (req.provider() == null ? "" : " com id " + req.provider()));
        }
        List<AppProperties.City> cities = selectCities(req.cities());
        List<SyncRunResponse> started = new ArrayList<>();
        for (EventProvider provider : selected) {
            SyncRun run = runs.start(provider.id(), SyncTrigger.MANUAL, admin.getId(), cityNames(cities));
            audit.record(admin, ModerationActionType.SYNC_TRIGGERED, "SYNC", run.getId(),
                    provider.id() + ": " + cityNames(cities));
            jobRunner.runAsync(() -> execute(run.getId(), run.getStartedAt(), provider, cities));
            started.add(runs.getSummary(run.getId()));
        }
        return started;
    }

    /** Disparo agendado: roda em sequência, pulando provedores que já estejam em execução. */
    public void runScheduled() {
        List<AppProperties.City> cities = props.sync().cities();
        for (EventProvider provider : providers) {
            if (!provider.isEnabled()) {
                continue;
            }
            try {
                SyncRun run = runs.start(provider.id(), SyncTrigger.SCHEDULED, null, cityNames(cities));
                execute(run.getId(), run.getStartedAt(), provider, cities);
            } catch (ConflictException e) {
                log.info("Sync de {} pulado: já em execução", provider.id());
            }
        }
    }

    void execute(Long runId, Instant startedAt, EventProvider provider, List<AppProperties.City> cities) {
        MDC.put("syncRunId", String.valueOf(runId));
        SyncRunService.Counters total = SyncRunService.Counters.zero();
        List<String> cityErrors = new ArrayList<>();
        String fatal = null;
        try {
            var resolver = upserts.genreResolver(provider.id());
            Instant from = clock.instant();
            Instant to = from.plus(Duration.ofDays(props.sync().daysAhead()));
            for (AppProperties.City city : cities) {
                try {
                    CityResult result = syncCity(runId, provider, city, from, to, resolver);
                    total = total.plus(result.counters());
                    // só conta como "faltou" quando a cidade veio inteira; se a busca foi cortada pelo limite
                    // de páginas, um evento ausente pode simplesmente não ter sido alcançado
                    if (result.complete()) {
                        upserts.markMissing(provider.id(), startedAt, city.latitude(), city.longitude(), city.radiusKm());
                    }
                } catch (ExternalProviderException e) {
                    if (e.getKind() == ExternalProviderException.Kind.AUTH) {
                        throw e;
                    }
                    log.warn("Sync {} / {} falhou: {}", provider.id(), city.name(), e.getMessage());
                    cityErrors.add(city.name() + ": " + e.getMessage());
                    runs.recordError(runId, null, "Cidade " + city.name() + ": " + e.getMessage(), null);
                }
            }
        } catch (ExternalProviderException e) {
            fatal = e.getMessage();
            log.error("Sync {} abortado: {}", provider.id(), e.getMessage());
        } catch (RuntimeException e) {
            fatal = "Erro inesperado: " + e.getMessage();
            log.error("Sync {} abortado por erro inesperado", provider.id(), e);
        } finally {
            String error = fatal != null ? fatal : cityErrors.isEmpty() ? null : String.join("; ", cityErrors);
            SyncRunStatus status = runs.finish(runId, total, error);
            metrics.recordRun(provider.id(), status, total, Duration.between(startedAt, clock.instant()));
            log.info("Sync {} concluído ({}): {}", provider.id(), status, total);
            MDC.remove("syncRunId");
        }
    }

    private CityResult syncCity(Long runId, EventProvider provider, AppProperties.City city,
                                Instant from, Instant to, PartyUpsertService.GenreResolver resolver) {
        EventQuery query = new EventQuery(city.name(), city.latitude(), city.longitude(), city.radiusKm(), from, to);
        int fetched = 0, created = 0, updated = 0, skipped = 0, failed = 0;
        boolean complete = false;
        for (int page = 0; page < props.sync().pagesPerCity(); page++) {
            ProviderPage result = provider.fetch(query, page);
            fetched += result.events().size() + result.skipped().size();
            skipped += result.skipped().size();
            for (ExternalEvent event : result.events()) {
                try {
                    switch (upserts.upsert(event, resolver)) {
                        case CREATED -> created++;
                        case UPDATED -> updated++;
                        case LOCKED -> skipped++;
                    }
                } catch (RuntimeException e) {
                    failed++;
                    runs.recordError(runId, event.externalId(), String.valueOf(e.getMessage()),
                            TextUtils.truncate(event.toString(), 2000));
                }
            }
            if (!result.hasNext()) {
                complete = true;
                break;
            }
        }
        log.info("Sync {} / {}: {} recebidos, {} criados, {} atualizados, {} ignorados, {} falhas{}",
                provider.id(), city.name(), fetched, created, updated, skipped, failed,
                complete ? "" : " (busca cortada pelo limite de páginas)");
        return new CityResult(new SyncRunService.Counters(fetched, created, updated, skipped, failed), complete);
    }

    private List<AppProperties.City> selectCities(@Nullable List<String> names) {
        List<AppProperties.City> all = props.sync().cities();
        if (names == null || names.isEmpty()) {
            return all;
        }
        Set<String> wanted = names.stream().map(TextUtils::normalizeCity).collect(Collectors.toSet());
        List<AppProperties.City> selected = all.stream()
                .filter(c -> wanted.contains(TextUtils.normalizeCity(c.name())))
                .toList();
        if (selected.size() != wanted.size()) {
            throw new BadRequestException("unknown-city", "Cidade não configurada em app.sync.cities");
        }
        return selected;
    }

    private static String cityNames(List<AppProperties.City> cities) {
        return TextUtils.truncate(cities.stream().map(AppProperties.City::name).collect(Collectors.joining(", ")), 1000);
    }

    /** {@code complete}: todas as páginas da cidade foram lidas (a busca não foi cortada). */
    private record CityResult(SyncRunService.Counters counters, boolean complete) {
    }
}
