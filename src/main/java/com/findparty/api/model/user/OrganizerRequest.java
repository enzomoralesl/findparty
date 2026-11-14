package com.findparty.api.model.user;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.findparty.api.model.common.BaseEntity;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "organizer_requests")
public class OrganizerRequest extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private @Nullable User user;

    @Column(nullable = false)
    private String message = "";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrganizerRequestStatus status = OrganizerRequestStatus.PENDING;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    private @Nullable User decidedBy;

    private @Nullable Instant decidedAt;

    private @Nullable String decisionNote;

    protected OrganizerRequest() {
    }

    public OrganizerRequest(User user, String message) {
        this.user = user;
        this.message = message;
    }

    public void decide(boolean approved, User admin, @Nullable String note, Instant now) {
        this.status = approved ? OrganizerRequestStatus.APPROVED : OrganizerRequestStatus.REJECTED;
        this.decidedBy = admin;
        this.decisionNote = note;
        this.decidedAt = now;
    }

    @SuppressWarnings("NullAway")
    public User getUser() { return user; }
    public String getMessage() { return message; }
    public OrganizerRequestStatus getStatus() { return status; }
    public @Nullable User getDecidedBy() { return decidedBy; }
    public @Nullable Instant getDecidedAt() { return decidedAt; }
    public @Nullable String getDecisionNote() { return decisionNote; }
}
