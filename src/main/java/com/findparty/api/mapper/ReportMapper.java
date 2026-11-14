package com.findparty.api.mapper;

import com.findparty.api.dto.response.report.ReportResponse;
import com.findparty.api.model.report.Report;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class ReportMapper {

    private final UserMapper userMapper;

    public ReportMapper(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    /** Visão de quem denunciou: sem dados de outros denunciantes. */
    public ReportResponse toOwnView(Report r) {
        return new ReportResponse(r.getId(), null, r.getTargetType(), r.getTargetPublicId(), r.getReason(),
                r.getDetails(), r.getStatus(), null, r.getCreatedAt(), r.getResolvedAt(), null);
    }

    public ReportResponse toAdminView(Report r, @Nullable Long openForTarget) {
        return new ReportResponse(r.getId(), userMapper.toSummary(r.getReporter()), r.getTargetType(),
                r.getTargetPublicId(), r.getReason(), r.getDetails(), r.getStatus(), openForTarget,
                r.getCreatedAt(), r.getResolvedAt(), r.getResolutionNote());
    }
}
