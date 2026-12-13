package com.findparty.api.model.venue;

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

/** Usuário que segue um local. Inserções e remoções são feitas por SQL idempotente no repository. */
@Entity
@Table(name = "venue_follows")
public class VenueFollow {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private @Nullable User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id")
    private @Nullable Venue venue;

    @Column(nullable = false, insertable = false, updatable = false)
    private @Nullable Instant createdAt;

    protected VenueFollow() {
    }

    @SuppressWarnings("NullAway")
    public User getUser() { return user; }
    @SuppressWarnings("NullAway")
    public Venue getVenue() { return venue; }
    public @Nullable Instant getCreatedAt() { return createdAt; }
}
