package com.findparty.api.model.user;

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

import org.hibernate.annotations.CreationTimestamp;
import org.jspecify.annotations.Nullable;

/**
 * Token de uso único enviado por e-mail (verificação, redefinição de senha, troca de e-mail). Só o hash
 * SHA-256 é persistido. {@code payload} carrega o dado da operação (o novo e-mail, na troca).
 */
@Entity
@Table(name = "user_tokens")
public class UserToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private @Nullable User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserTokenType type = UserTokenType.EMAIL_VERIFICATION;

    @Column(nullable = false, unique = true)
    private String tokenHash = "";

    private @Nullable String payload;

    @Column(nullable = false)
    private Instant expiresAt = Instant.EPOCH;

    private @Nullable Instant usedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private @Nullable Instant createdAt;

    protected UserToken() {
    }

    public UserToken(User user, UserTokenType type, String tokenHash, @Nullable String payload, Instant expiresAt) {
        this.user = user;
        this.type = type;
        this.tokenHash = tokenHash;
        this.payload = payload;
        this.expiresAt = expiresAt;
    }

    public boolean isUsable(Instant now) {
        return usedAt == null && expiresAt.isAfter(now);
    }

    public void markUsed(Instant now) {
        this.usedAt = now;
    }

    @SuppressWarnings("NullAway")
    public User getUser() { return user; }
    public UserTokenType getType() { return type; }
    public @Nullable String getPayload() { return payload; }
    public Instant getExpiresAt() { return expiresAt; }
}
