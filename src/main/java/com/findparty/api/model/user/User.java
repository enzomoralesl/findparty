package com.findparty.api.model.user;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.findparty.api.model.common.BaseEntity;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "users")
public class User extends BaseEntity {

    @Column(nullable = false, unique = true, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(nullable = false)
    private String name = "";

    @Column(nullable = false)
    private String username = "";

    @Column(nullable = false)
    private String email = "";

    @Column(nullable = false)
    private String passwordHash = "";

    @Column(nullable = false)
    private String city = "";

    private @Nullable String photoKey;

    private @Nullable String bio;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role = Role.USER;

    private boolean enabled = true;

    private @Nullable Instant deletedAt;

    protected User() {
    }

    public User(String name, String username, String email, String passwordHash, String city) {
        this.name = name;
        this.username = username;
        this.email = email;
        this.passwordHash = passwordHash;
        this.city = city;
    }

    /** Soft delete com anonimização (LGPD): libera e-mail/username e remove dados pessoais. */
    public void anonymizeAndDelete(Instant now) {
        String tag = "deleted_" + getId();
        this.name = "Usuário removido";
        this.username = tag;
        this.email = tag + "@deleted.invalid";
        this.passwordHash = "!";
        this.photoKey = null;
        this.bio = null;
        this.enabled = false;
        this.deletedAt = now;
    }

    public boolean isActive() {
        return enabled && deletedAt == null;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public UUID getPublicId() { return publicId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public @Nullable String getPhotoKey() { return photoKey; }
    public void setPhotoKey(@Nullable String photoKey) { this.photoKey = photoKey; }
    public @Nullable String getBio() { return bio; }
    public void setBio(@Nullable String bio) { this.bio = bio; }
    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public @Nullable Instant getDeletedAt() { return deletedAt; }
}
