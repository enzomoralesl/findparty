package com.findparty.api.model.follow;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.findparty.api.model.user.User;
import org.jspecify.annotations.Nullable;

/** Pedido para seguir uma conta privada, à espera da decisão do dono da conta. */
@Entity
@Table(name = "follow_requests")
public class FollowRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requester_id")
    private @Nullable User requester;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "target_id")
    private @Nullable User target;

    @Column(nullable = false, insertable = false, updatable = false)
    private @Nullable Instant createdAt;

    protected FollowRequest() {
    }

    @SuppressWarnings("NullAway")
    public User getRequester() { return requester; }
    @SuppressWarnings("NullAway")
    public User getTarget() { return target; }
    public @Nullable Instant getCreatedAt() { return createdAt; }
}
