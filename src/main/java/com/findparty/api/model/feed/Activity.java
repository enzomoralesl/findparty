package com.findparty.api.model.feed;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.User;
import org.jspecify.annotations.Nullable;

/** Entrada do feed: "fulano curtiu/avaliou/comentou/criou a festa X". */
@Entity
@Table(name = "activities")
public class Activity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "actor_id")
    private @Nullable User actor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ActivityType type = ActivityType.PARTY_LIKED;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id")
    private @Nullable Party party;

    /** Id interno do objeto relacionado (avaliação, comentário, post), quando houver. */
    private @Nullable Long refId;

    @Column(nullable = false)
    private Instant createdAt = Instant.EPOCH;

    protected Activity() {
    }

    public Activity(User actor, ActivityType type, Party party, @Nullable Long refId, Instant createdAt) {
        this.actor = actor;
        this.type = type;
        this.party = party;
        this.refId = refId;
        this.createdAt = createdAt;
    }

    @SuppressWarnings("NullAway")
    public Long getId() { return id; }
    @SuppressWarnings("NullAway")
    public User getActor() { return actor; }
    public ActivityType getType() { return type; }
    @SuppressWarnings("NullAway")
    public Party getParty() { return party; }
    public @Nullable Long getRefId() { return refId; }
    public Instant getCreatedAt() { return createdAt; }
}
