package com.findparty.api.mapper;

import java.util.List;

import com.findparty.api.dto.response.sync.SyncRunDetailResponse;
import com.findparty.api.dto.response.sync.SyncRunResponse;
import com.findparty.api.model.sync.SyncRun;
import com.findparty.api.model.sync.SyncRunError;
import org.springframework.stereotype.Component;

@Component
public class SyncRunMapper {

    public SyncRunResponse toResponse(SyncRun r) {
        return new SyncRunResponse(r.getId(), r.getProvider(), r.getTrigger(), r.getCities(), r.getStatus(),
                r.getStartedAt(), r.getFinishedAt(), r.getFetched(), r.getCreated(), r.getUpdated(),
                r.getSkipped(), r.getFailed(), r.getErrorMessage());
    }

    public SyncRunDetailResponse toDetail(SyncRun r, List<SyncRunError> errors) {
        return new SyncRunDetailResponse(toResponse(r), errors.stream()
                .map(e -> new SyncRunDetailResponse.ErrorItem(e.getExternalId(), e.getMessage(), e.getCreatedAt()))
                .toList());
    }
}
