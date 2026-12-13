package com.findparty.api.model.audit;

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

import com.findparty.api.model.user.User;
import org.jspecify.annotations.Nullable;

/** Registro de auditoria de uma ação de moderação: quem fez, o quê e em qual alvo. Nunca é alterado. */
@Entity
@Table(name = "moderation_actions")
public class ModerationAction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "actor_id", updatable = false)
    private @Nullable User actor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ModerationActionType action = ModerationActionType.USER_ROLE_CHANGED;

    @Column(nullable = false, updatable = false)
    private String targetType = "";

    @Column(nullable = false, updatable = false)
    private String targetId = "";

    @Column(updatable = false)
    private @Nullable String details;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.EPOCH;

    protected ModerationAction() {
    }

    public ModerationAction(User actor, ModerationActionType action, String targetType, String targetId,
                            @Nullable String details, Instant createdAt) {
        this.actor = actor;
        this.action = action;
        this.targetType = targetType;
        this.targetId = targetId;
        this.details = details == null || details.length() <= 1000 ? details : details.substring(0, 1000);
        this.createdAt = createdAt;
    }

    @SuppressWarnings("NullAway")
    public Long getId() { return id; }
    @SuppressWarnings("NullAway")
    public User getActor() { return actor; }
    public ModerationActionType getAction() { return action; }
    public String getTargetType() { return targetType; }
    public String getTargetId() { return targetId; }
    public @Nullable String getDetails() { return details; }
    public Instant getCreatedAt() { return createdAt; }
}
