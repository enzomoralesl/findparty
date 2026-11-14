package com.findparty.api.model.sync;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.jspecify.annotations.Nullable;

/** Log de uma execução de sincronização com um provedor de eventos. */
@Entity
@Table(name = "sync_runs")
public class SyncRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(nullable = false)
    private String provider = "";

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false)
    private SyncTrigger trigger = SyncTrigger.SCHEDULED;

    @Column(name = "triggered_by")
    private @Nullable Long triggeredBy;

    private @Nullable String cities;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SyncRunStatus status = SyncRunStatus.RUNNING;

    @Column(nullable = false)
    private Instant startedAt = Instant.EPOCH;

    private @Nullable Instant finishedAt;

    private int fetched;
    private int created;
    private int updated;
    private int skipped;
    private int failed;

    private @Nullable String errorMessage;

    protected SyncRun() {
    }

    public SyncRun(String provider, SyncTrigger trigger, @Nullable Long triggeredBy, String cities, Instant startedAt) {
        this.provider = provider;
        this.trigger = trigger;
        this.triggeredBy = triggeredBy;
        this.cities = cities;
        this.startedAt = startedAt;
    }

    public void finish(SyncRunStatus status, int fetched, int created, int updated, int skipped, int failed,
                       @Nullable String errorMessage, Instant now) {
        this.status = status;
        this.fetched = fetched;
        this.created = created;
        this.updated = updated;
        this.skipped = skipped;
        this.failed = failed;
        this.errorMessage = errorMessage == null ? null : truncate(errorMessage, 2000);
        this.finishedAt = now;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    @SuppressWarnings("NullAway")
    public Long getId() { return id; }
    public String getProvider() { return provider; }
    public SyncTrigger getTrigger() { return trigger; }
    public @Nullable Long getTriggeredBy() { return triggeredBy; }
    public @Nullable String getCities() { return cities; }
    public SyncRunStatus getStatus() { return status; }
    public Instant getStartedAt() { return startedAt; }
    public @Nullable Instant getFinishedAt() { return finishedAt; }
    public int getFetched() { return fetched; }
    public int getCreated() { return created; }
    public int getUpdated() { return updated; }
    public int getSkipped() { return skipped; }
    public int getFailed() { return failed; }
    public @Nullable String getErrorMessage() { return errorMessage; }
}
