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

@Entity
@Table(name = "follows")
public class Follow {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "follower_id")
    private @Nullable User follower;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "followee_id")
    private @Nullable User followee;

    @Column(nullable = false, insertable = false, updatable = false)
    private @Nullable Instant createdAt;

    protected Follow() {
    }

    @SuppressWarnings("NullAway")
    public User getFollower() { return follower; }
    @SuppressWarnings("NullAway")
    public User getFollowee() { return followee; }
    public @Nullable Instant getCreatedAt() { return createdAt; }
}
