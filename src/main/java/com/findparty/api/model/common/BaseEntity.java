package com.findparty.api.model.common;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;

import org.hibernate.Hibernate;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.jspecify.annotations.Nullable;

/** Base das entidades mutáveis: id interno, timestamps e versão (optimistic locking). */
@MappedSuperclass
public abstract class BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private @Nullable Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private @Nullable Instant updatedAt;

    @Version
    private long version;

    public Long getId() {
        if (id == null) {
            throw new IllegalStateException("Entidade ainda não persistida");
        }
        return id;
    }

    public boolean isNew() {
        return id == null;
    }

    public Instant getCreatedAt() {
        return createdAt == null ? Instant.now() : createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt == null ? getCreatedAt() : updatedAt;
    }

    public long getVersion() {
        return version;
    }

    /** Apenas para testes unitários (entidades não persistidas). */
    public void assignIdForTesting(long id) {
        this.id = id;
    }

    /** Apenas para testes unitários: simula uma entidade criada em uma data conhecida. */
    public void assignCreatedAtForTesting(Instant createdAt) {
        this.createdAt = createdAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        BaseEntity other = (BaseEntity) o;
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Hibernate.getClass(this).hashCode();
    }
}
