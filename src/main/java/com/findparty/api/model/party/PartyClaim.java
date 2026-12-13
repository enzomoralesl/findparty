package com.findparty.api.model.party;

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
import com.findparty.api.model.user.User;
import org.jspecify.annotations.Nullable;

/** Pedido de um organizador para assumir uma festa importada. Decidido por um ADMIN. */
@Entity
@Table(name = "party_claims")
public class PartyClaim extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id")
    private @Nullable Party party;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private @Nullable User user;

    @Column(nullable = false)
    private String message = "";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PartyClaimStatus status = PartyClaimStatus.PENDING;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    private @Nullable User decidedBy;

    private @Nullable Instant decidedAt;

    private @Nullable String decisionNote;

    protected PartyClaim() {
    }

    public PartyClaim(Party party, User user, String message) {
        this.party = party;
        this.user = user;
        this.message = message;
    }

    public void decide(boolean approved, User admin, @Nullable String note, Instant now) {
        this.status = approved ? PartyClaimStatus.APPROVED : PartyClaimStatus.REJECTED;
        this.decidedBy = admin;
        this.decisionNote = note;
        this.decidedAt = now;
    }

    @SuppressWarnings("NullAway")
    public Party getParty() { return party; }
    @SuppressWarnings("NullAway")
    public User getUser() { return user; }
    public String getMessage() { return message; }
    public PartyClaimStatus getStatus() { return status; }
    public @Nullable Instant getDecidedAt() { return decidedAt; }
    public @Nullable String getDecisionNote() { return decisionNote; }
}
