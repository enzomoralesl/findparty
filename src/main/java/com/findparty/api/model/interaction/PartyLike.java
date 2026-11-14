package com.findparty.api.model.interaction;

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

import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.User;
import org.jspecify.annotations.Nullable;

/** Like (um por usuário por festa). Inserções/remoções são feitas por SQL idempotente no repository. */
@Entity
@Table(name = "party_likes")
public class PartyLike {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private @Nullable User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id")
    private @Nullable Party party;

    @Column(nullable = false, insertable = false, updatable = false)
    private @Nullable Instant createdAt;

    protected PartyLike() {
    }

    public @Nullable User getUser() { return user; }
    public @Nullable Party getParty() { return party; }
    public @Nullable Instant getCreatedAt() { return createdAt; }
}
