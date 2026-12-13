package com.findparty.api.model.notification;

import java.time.Instant;
import java.util.UUID;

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

/**
 * Notificação dentro do app. {@code targetPublicId} aponta para o comentário ou post relacionado, quando
 * houver, para o cliente abrir o conteúdo certo.
 */
@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipient_id")
    private @Nullable User recipient;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationType type = NotificationType.NEW_FOLLOWER;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id")
    private @Nullable User actor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_id")
    private @Nullable Party party;

    private @Nullable UUID targetPublicId;

    @Column(nullable = false)
    private Instant createdAt = Instant.EPOCH;

    private @Nullable Instant readAt;

    /** Título e data da festa no momento do aviso, para notificações de festa que não pode mais ser aberta. */
    private @Nullable String snapshotTitle;

    private @Nullable Instant snapshotStartsAt;

    protected Notification() {
    }

    public Notification(User recipient, NotificationType type, @Nullable User actor, @Nullable Party party,
                        @Nullable UUID targetPublicId, Instant createdAt) {
        this.recipient = recipient;
        this.type = type;
        this.actor = actor;
        this.party = party;
        this.targetPublicId = targetPublicId;
        this.createdAt = createdAt;
    }

    @SuppressWarnings("NullAway")
    public Long getId() { return id; }
    public NotificationType getType() { return type; }
    public @Nullable User getActor() { return actor; }
    public @Nullable Party getParty() { return party; }
    public @Nullable UUID getTargetPublicId() { return targetPublicId; }
    public Instant getCreatedAt() { return createdAt; }
    public @Nullable Instant getReadAt() { return readAt; }
    public @Nullable String getSnapshotTitle() { return snapshotTitle; }
    public @Nullable Instant getSnapshotStartsAt() { return snapshotStartsAt; }
}
