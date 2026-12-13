package com.findparty.api.model.user;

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

import org.jspecify.annotations.Nullable;

/** Bloqueio entre usuários. Inserções e remoções são feitas por SQL idempotente no repository. */
@Entity
@Table(name = "user_blocks")
public class UserBlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "blocker_id")
    private @Nullable User blocker;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "blocked_id")
    private @Nullable User blocked;

    @Column(nullable = false, insertable = false, updatable = false)
    private @Nullable Instant createdAt;

    protected UserBlock() {
    }

    @SuppressWarnings("NullAway")
    public User getBlocker() { return blocker; }
    @SuppressWarnings("NullAway")
    public User getBlocked() { return blocked; }
    public @Nullable Instant getCreatedAt() { return createdAt; }
}
