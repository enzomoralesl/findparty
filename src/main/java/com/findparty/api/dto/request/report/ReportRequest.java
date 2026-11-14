package com.findparty.api.dto.request.report;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.findparty.api.model.report.ReportReason;
import com.findparty.api.model.report.ReportTargetType;
import org.jspecify.annotations.Nullable;

/** {@code targetId} é o id público (UUID) da festa, comentário ou post. */
public record ReportRequest(@NotNull ReportTargetType targetType,
                            @NotNull UUID targetId,
                            @NotNull ReportReason reason,
                            @Nullable @Size(max = 1000) String details) {
}
