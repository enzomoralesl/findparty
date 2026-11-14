package com.findparty.api.model.report;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.findparty.api.model.common.BaseEntity;
import com.findparty.api.model.user.User;
import org.jspecify.annotations.Nullable;

/** Denúncia de festa, comentário ou post. Um usuário denuncia cada alvo uma única vez. */
@Entity
@Table(name = "reports")
public class Report extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reporter_id")
    private @Nullable User reporter;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReportTargetType targetType = ReportTargetType.PARTY;

    @Column(nullable = false)
    private UUID targetPublicId = new UUID(0, 0);

    /** Id interno do autor/organizador do conteúdo denunciado (nulo em festas importadas). */
    private @Nullable Long targetOwnerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReportReason reason = ReportReason.OTHER;

    private @Nullable String details;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReportStatus status = ReportStatus.OPEN;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resolved_by")
    private @Nullable User resolvedBy;

    private @Nullable Instant resolvedAt;

    private @Nullable String resolutionNote;

    protected Report() {
    }

    public Report(User reporter, ReportTargetType targetType, UUID targetPublicId, @Nullable Long targetOwnerId,
                  ReportReason reason, @Nullable String details) {
        this.reporter = reporter;
        this.targetType = targetType;
        this.targetPublicId = targetPublicId;
        this.targetOwnerId = targetOwnerId;
        this.reason = reason;
        this.details = details;
    }

    @SuppressWarnings("NullAway")
    public User getReporter() { return reporter; }
    public ReportTargetType getTargetType() { return targetType; }
    public UUID getTargetPublicId() { return targetPublicId; }
    public @Nullable Long getTargetOwnerId() { return targetOwnerId; }
    public ReportReason getReason() { return reason; }
    public @Nullable String getDetails() { return details; }
    public ReportStatus getStatus() { return status; }
    public @Nullable User getResolvedBy() { return resolvedBy; }
    public @Nullable Instant getResolvedAt() { return resolvedAt; }
    public @Nullable String getResolutionNote() { return resolutionNote; }
}
