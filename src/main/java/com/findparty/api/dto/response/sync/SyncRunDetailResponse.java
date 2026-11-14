package com.findparty.api.dto.response.sync;

import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;

public record SyncRunDetailResponse(SyncRunResponse run, List<ErrorItem> errors) {

    public record ErrorItem(@Nullable String externalId, String message, @Nullable Instant at) {
    }
}
