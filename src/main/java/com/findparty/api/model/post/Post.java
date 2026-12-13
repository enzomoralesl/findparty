package com.findparty.api.model.post;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import com.findparty.api.model.common.BaseEntity;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.User;
import org.jspecify.annotations.Nullable;

/** Post de um usuário sobre uma festa (texto + até 4 imagens). */
@Entity
@Table(name = "posts")
public class Post extends BaseEntity {

    @Column(nullable = false, unique = true, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id")
    private @Nullable User author;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id")
    private @Nullable Party party;

    @Column(nullable = false)
    private String text = "";

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "post_images", joinColumns = @JoinColumn(name = "post_id"))
    @OrderColumn(name = "position")
    @Column(name = "storage_key", nullable = false)
    private List<String> imageKeys = new ArrayList<>();

    @Column(insertable = false, updatable = false)
    private int commentCount;

    private @Nullable Instant editedAt;

    private @Nullable Instant deletedAt;

    private boolean hiddenByReports;

    protected Post() {
    }

    public Post(User author, Party party, String text, List<String> imageKeys) {
        this.author = author;
        this.party = party;
        this.text = text;
        this.imageKeys.addAll(imageKeys);
    }

    public void edit(String text, List<String> imageKeys, Instant now) {
        this.text = text;
        this.imageKeys.clear();
        this.imageKeys.addAll(imageKeys);
        this.editedAt = now;
    }

    public void softDelete(Instant now) {
        this.deletedAt = now;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    /** Ocultação automática por excesso de denúncias (reversível pela moderação). */
    public void hideByReports(Instant now) {
        this.deletedAt = now;
        this.hiddenByReports = true;
    }

    /** Desfaz a ocultação automática (denúncias improcedentes). */
    public void restoreFromReports() {
        if (hiddenByReports) {
            this.deletedAt = null;
            this.hiddenByReports = false;
        }
    }

    public boolean isHiddenByReports() {
        return hiddenByReports;
    }

    /** Remoção decidida pela moderação: definitiva, mesmo que o post só estivesse oculto por denúncias. */
    public void confirmRemoval(Instant now) {
        if (deletedAt == null) {
            this.deletedAt = now;
        }
        this.hiddenByReports = false;
    }

    public UUID getPublicId() { return publicId; }
    @SuppressWarnings("NullAway")
    public User getAuthor() { return author; }
    @SuppressWarnings("NullAway")
    public Party getParty() { return party; }
    public String getText() { return text; }
    public List<String> getImageKeys() { return imageKeys; }
    public int getCommentCount() { return commentCount; }
    public @Nullable Instant getEditedAt() { return editedAt; }
}
