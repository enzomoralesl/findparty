package com.findparty.api.mapper;

import com.findparty.api.dto.response.audit.AuditEntryResponse;
import com.findparty.api.model.audit.ModerationAction;
import org.springframework.stereotype.Component;

@Component
public class AuditMapper {

    private final UserMapper userMapper;

    public AuditMapper(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    public AuditEntryResponse toResponse(ModerationAction a) {
        return new AuditEntryResponse(a.getId(), userMapper.toSummary(a.getActor()), a.getAction(),
                a.getTargetType(), a.getTargetId(), a.getDetails(), a.getCreatedAt());
    }
}
