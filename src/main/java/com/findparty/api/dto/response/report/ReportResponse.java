package com.findparty.api.dto.response.report;

import java.time.Instant;
import java.util.UUID;

import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.model.report.ReportReason;
import com.findparty.api.model.report.ReportStatus;
import com.findparty.api.model.report.ReportTargetType;
import org.jspecify.annotations.Nullable;

/** {@code openReportsForTarget}: quantas denúncias abertas o mesmo conteúdo tem (só na visão do ADMIN). */
public record ReportResponse(Long id,
                             @Nullable UserSummary reporter,
                             ReportTargetType targetType,
                             UUID targetId,
                             ReportReason reason,
                             @Nullable String details,
                             ReportStatus status,
                             @Nullable Long openReportsForTarget,
                             Instant createdAt,
                             @Nullable Instant resolvedAt,
                             @Nullable String resolutionNote) {
}
