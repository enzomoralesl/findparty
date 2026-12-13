package com.findparty.api.service.audit;

import java.time.Clock;

import com.findparty.api.dto.response.audit.AuditEntryResponse;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.mapper.AuditMapper;
import com.findparty.api.model.audit.ModerationAction;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.audit.ModerationActionRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Trilha de auditoria da moderação. Os services chamam {@link #record} dentro da própria transação da ação:
 * se a ação falhar, o registro não fica; se o registro falhar, a ação é desfeita.
 */
@Service
public class AuditService {

    private final ModerationActionRepository actions;
    private final AuditMapper mapper;
    private final Clock clock;

    public AuditService(ModerationActionRepository actions, AuditMapper mapper, Clock clock) {
        this.actions = actions;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional
    public void record(User actor, ModerationActionType action, String targetType, Object targetId,
                       @Nullable String details) {
        actions.save(new ModerationAction(actor, action, targetType, String.valueOf(targetId), details, clock.instant()));
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditEntryResponse> list(@Nullable ModerationActionType action, @Nullable String targetType,
                                                 Pageable pageable) {
        return PageResponse.of(actions.search(action == null ? "" : action.name(),
                targetType == null ? "" : targetType.strip().toUpperCase(), pageable), mapper::toResponse);
    }
}
