package com.findparty.api.dto.response.report;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.model.report.ReportReason;
import com.findparty.api.model.report.ReportStatus;
import com.findparty.api.model.report.ReportTargetType;
import org.jspecify.annotations.Nullable;

/**
 * {@code openReportsForTarget}: quantas denúncias abertas o mesmo conteúdo tem. {@code content}: o conteúdo
 * denunciado, mesmo oculto ou removido; nulo se ele já não existe. Os dois só vêm na visão do ADMIN.
 */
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
                             @Nullable String resolutionNote,
                             @Nullable ReportedContent content) {

    /**
     * {@code author}: autor do conteúdo ou organizador da festa. {@code text}: texto do conteúdo ou título da festa.
     * {@code postId} só vem em post e em comentário de post; {@code score}, em avaliação. {@code visible}: falso
     * quando está oculto por denúncias ou já foi removido.
     */
    public record ReportedContent(@Nullable UserSummary author, @Nullable String text, List<String> imageUrls,
                                  UUID partyId, String partyTitle, @Nullable UUID postId, @Nullable Integer score,
                                  boolean visible) {
    }
}
