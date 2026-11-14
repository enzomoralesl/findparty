package com.findparty.api.service.sync;

import java.time.Clock;
import java.time.Duration;

import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.sync.SyncRunDetailResponse;
import com.findparty.api.dto.response.sync.SyncRunResponse;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.SyncRunMapper;
import com.findparty.api.model.sync.SyncRun;
import com.findparty.api.model.sync.SyncRunError;
import com.findparty.api.model.sync.SyncRunStatus;
import com.findparty.api.model.sync.SyncTrigger;
import com.findparty.api.repository.sync.SyncRunErrorRepository;
import com.findparty.api.repository.sync.SyncRunRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Log das execuções do sync. Cada escrita roda em transação própria (REQUIRES_NEW) para que o histórico
 * sobreviva a falhas no meio da execução. O índice único parcial (provider WHERE status = RUNNING) impede
 * execuções simultâneas do mesmo provedor, inclusive entre instâncias.
 */
@Service
public class SyncRunService {

    /** RUNNING há mais que isso = instância caiu no meio; é marcada FAILED para liberar novas execuções. */
    static final Duration STALE_AFTER = Duration.ofHours(2);

    private final SyncRunRepository runs;
    private final SyncRunErrorRepository errors;
    private final SyncRunMapper mapper;
    private final Clock clock;

    public SyncRunService(SyncRunRepository runs, SyncRunErrorRepository errors, SyncRunMapper mapper, Clock clock) {
        this.runs = runs;
        this.errors = errors;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public SyncRun start(String provider, SyncTrigger trigger, @Nullable Long triggeredBy, String cities) {
        runs.failStale(clock.instant().minus(STALE_AFTER), clock.instant(), SyncRunStatus.RUNNING, SyncRunStatus.FAILED);
        try {
            return runs.saveAndFlush(new SyncRun(provider, trigger, triggeredBy, cities, clock.instant()));
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("sync-running", "Já existe uma sincronização em andamento para " + provider);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public SyncRunStatus finish(Long runId, Counters c, @Nullable String errorMessage) {
        SyncRun run = runs.findById(runId).orElseThrow(() -> new NotFoundException("Execução"));
        SyncRunStatus status;
        if (errorMessage != null && c.created() + c.updated() == 0) {
            status = SyncRunStatus.FAILED;
        } else if (errorMessage != null || c.failed() > 0) {
            status = SyncRunStatus.PARTIAL;
        } else {
            status = SyncRunStatus.SUCCESS;
        }
        run.finish(status, c.fetched(), c.created(), c.updated(), c.skipped(), c.failed(), errorMessage, clock.instant());
        return status;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordError(Long runId, @Nullable String externalId, String message, @Nullable String payload) {
        errors.save(new SyncRunError(runId, externalId, message, payload));
    }

    @Transactional(readOnly = true)
    public PageResponse<SyncRunResponse> list(@Nullable String provider, @Nullable SyncRunStatus status, Pageable pageable) {
        return PageResponse.of(runs.search(provider == null ? "" : provider, status == null ? "" : status.name(),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())), mapper::toResponse);
    }

    @Transactional(readOnly = true)
    public SyncRunDetailResponse get(Long runId) {
        SyncRun run = runs.findById(runId).orElseThrow(() -> new NotFoundException("Execução"));
        return mapper.toDetail(run, errors.findBySyncRunIdOrderByIdAsc(runId, Limit.of(200)));
    }

    @Transactional(readOnly = true)
    public SyncRunResponse getSummary(Long runId) {
        return mapper.toResponse(runs.findById(runId).orElseThrow(() -> new NotFoundException("Execução")));
    }

    /** Contadores acumulados durante uma execução. */
    public record Counters(int fetched, int created, int updated, int skipped, int failed) {

        public static Counters zero() {
            return new Counters(0, 0, 0, 0, 0);
        }

        public Counters plus(Counters o) {
            return new Counters(fetched + o.fetched, created + o.created, updated + o.updated,
                    skipped + o.skipped, failed + o.failed);
        }
    }
}
