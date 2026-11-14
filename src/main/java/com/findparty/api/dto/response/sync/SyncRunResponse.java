package com.findparty.api.dto.response.sync;

import java.time.Instant;

import com.findparty.api.model.sync.SyncRunStatus;
import com.findparty.api.model.sync.SyncTrigger;
import org.jspecify.annotations.Nullable;

public record SyncRunResponse(Long id,
                              String provider,
                              SyncTrigger trigger,
                              @Nullable String cities,
                              SyncRunStatus status,
                              Instant startedAt,
                              @Nullable Instant finishedAt,
                              int fetched,
                              int created,
                              int updated,
                              int skipped,
                              int failed,
                              @Nullable String errorMessage) {
}
