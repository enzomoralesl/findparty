package com.findparty.api.model.sync;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "sync_run_errors")
public class SyncRunError {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "sync_run_id", nullable = false)
    private Long syncRunId = 0L;

    private @Nullable String externalId;

    @Column(nullable = false)
    private String message = "";

    private @Nullable String payloadExcerpt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private @Nullable Instant createdAt;

    protected SyncRunError() {
    }

    public SyncRunError(Long syncRunId, @Nullable String externalId, String message, @Nullable String payloadExcerpt) {
        this.syncRunId = syncRunId;
        this.externalId = externalId;
        this.message = message.length() > 2000 ? message.substring(0, 2000) : message;
        this.payloadExcerpt = payloadExcerpt == null || payloadExcerpt.length() <= 2000
                ? payloadExcerpt : payloadExcerpt.substring(0, 2000);
    }

    public Long getSyncRunId() { return syncRunId; }
    public @Nullable String getExternalId() { return externalId; }
    public String getMessage() { return message; }
    public @Nullable String getPayloadExcerpt() { return payloadExcerpt; }
    public @Nullable Instant getCreatedAt() { return createdAt; }
}
