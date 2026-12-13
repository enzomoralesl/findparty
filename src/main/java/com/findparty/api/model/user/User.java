package com.findparty.api.model.user;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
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

    /** Nome exibido em comentários e posts de uma conta excluída (as conversas são preservadas). */
    public static final String DELETED_NAME = "Conta excluída";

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

    private @Nullable LocalDate birthDate;

    private @Nullable Instant termsAcceptedAt;

    private @Nullable String termsVersion;

    private @Nullable Instant emailVerifiedAt;

    private @Nullable Instant usernameChangedAt;

    private int failedLoginCount;

    private @Nullable Instant lockedUntil;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AttendanceVisibility attendanceVisibility = AttendanceVisibility.FOLLOWERS;

    /** Conta privada: só seguidores aprovados veem a atividade; seguir vira um pedido. */
    private boolean privateAccount;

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
        this.name = DELETED_NAME;
        this.username = tag;
        this.email = tag + "@deleted.invalid";
        this.passwordHash = "!";
        this.photoKey = null;
        this.bio = null;
        this.birthDate = null;
        this.emailVerifiedAt = null;
        this.privateAccount = false;
        this.enabled = false;
        this.deletedAt = now;
    }

    /** ATIVA, BANIDA ou EXCLUIDA. */
    public AccountState accountState() {
        if (deletedAt != null) {
            return AccountState.EXCLUIDA;
        }
        return enabled ? AccountState.ATIVA : AccountState.BANIDA;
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

    public boolean isOrganizerOrAdmin() {
        return role == Role.ORGANIZER || role == Role.ADMIN;
    }

    public void acceptTerms(String version, Instant now) {
        this.termsVersion = version;
        this.termsAcceptedAt = now;
    }

    /** Idade completa na data informada; {@code null} se a data de nascimento não é conhecida. */
    public @Nullable Integer ageOn(LocalDate date) {
        return birthDate == null ? null : Period.between(birthDate, date).getYears();
    }

    public boolean isEmailVerified() {
        return emailVerifiedAt != null;
    }

    public void markEmailVerified(Instant now) {
        if (emailVerifiedAt == null) {
            this.emailVerifiedAt = now;
        }
    }

    /** Troca confirmada pelo link enviado ao novo endereço, que por isso já fica verificado. */
    public void changeEmail(String newEmail, Instant now) {
        this.email = newEmail;
        this.emailVerifiedAt = now;
    }

    public void changeUsername(String newUsername, Instant now) {
        this.username = newUsername;
        this.usernameChangedAt = now;
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** Conta uma falha de login. Retorna {@code true} se esta falha bloqueou a conta. */
    public boolean registerFailedLogin(Instant now, int maxFailures, Duration lockDuration) {
        failedLoginCount++;
        if (failedLoginCount >= maxFailures) {
            lockedUntil = now.plus(lockDuration);
            failedLoginCount = 0;
            return true;
        }
        return false;
    }

    public void registerSuccessfulLogin() {
        failedLoginCount = 0;
        lockedUntil = null;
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
    public @Nullable LocalDate getBirthDate() { return birthDate; }
    public void setBirthDate(@Nullable LocalDate birthDate) { this.birthDate = birthDate; }
    public @Nullable Instant getTermsAcceptedAt() { return termsAcceptedAt; }
    public @Nullable String getTermsVersion() { return termsVersion; }
    public @Nullable Instant getEmailVerifiedAt() { return emailVerifiedAt; }
    public @Nullable Instant getUsernameChangedAt() { return usernameChangedAt; }
    public @Nullable Instant getLockedUntil() { return lockedUntil; }
    public AttendanceVisibility getAttendanceVisibility() { return attendanceVisibility; }
    public void setAttendanceVisibility(AttendanceVisibility attendanceVisibility) { this.attendanceVisibility = attendanceVisibility; }
    public boolean isPrivateAccount() { return privateAccount; }
    public void setPrivateAccount(boolean privateAccount) { this.privateAccount = privateAccount; }
}
