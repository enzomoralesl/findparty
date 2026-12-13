package com.findparty.api.model.comment;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.findparty.api.model.common.BaseEntity;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.user.User;
import org.jspecify.annotations.Nullable;

/**
 * Comentário em uma festa OU em um post (exatamente um alvo, garantido por CHECK no banco).
 * Respostas têm 1 nível: {@code parent} sempre aponta para um comentário de topo.
 */
@Entity
@Table(name = "comments")
public class Comment extends BaseEntity {

    @Column(nullable = false, unique = true, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id")
    private @Nullable User author;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_id", updatable = false)
    private @Nullable Party party;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "post_id", updatable = false)
    private @Nullable Post post;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id", updatable = false)
    private @Nullable Comment parent;

    @Column(nullable = false)
    private String text = "";

    @Column(insertable = false, updatable = false)
    private int replyCount;

    private @Nullable Instant editedAt;

    private @Nullable Instant deletedAt;

    private boolean deletedByModerator;

    private boolean hiddenByReports;

    protected Comment() {
    }

    /** Ocultação automática por excesso de denúncias (reversível pela moderação). */
    public void hideByReports(Instant now) {
        softDelete(now, true);
        this.hiddenByReports = true;
    }

    /** Desfaz a ocultação automática (denúncias improcedentes). */
    public void restoreFromReports() {
        if (hiddenByReports) {
            this.deletedAt = null;
            this.deletedByModerator = false;
            this.hiddenByReports = false;
        }
    }

    public boolean isHiddenByReports() {
        return hiddenByReports;
    }

    /** Remoção decidida pela moderação: definitiva, mesmo que o comentário só estivesse oculto por denúncias. */
    public void confirmRemoval(Instant now) {
        if (deletedAt == null) {
            this.deletedAt = now;
        }
        this.deletedByModerator = true;
        this.hiddenByReports = false;
    }

    public static Comment onParty(User author, Party party, @Nullable Comment parent, String text) {
        Comment c = new Comment();
        c.author = author;
        c.party = party;
        c.parent = parent;
        c.text = text;
        return c;
    }

    public static Comment onPost(User author, Post post, @Nullable Comment parent, String text) {
        Comment c = new Comment();
        c.author = author;
        c.post = post;
        c.parent = parent;
        c.text = text;
        return c;
    }

    public void edit(String text, Instant now) {
        this.text = text;
        this.editedAt = now;
    }

    public void softDelete(Instant now, boolean byModerator) {
        this.deletedAt = now;
        this.deletedByModerator = byModerator;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public boolean isReply() {
        return parent != null;
    }

    /** Festa à qual o comentário pertence (direto ou via post). */
    public Party targetParty() {
        if (party != null) {
            return party;
        }
        if (post != null) {
            return post.getParty();
        }
        throw new IllegalStateException("Comentário sem alvo");
    }

    public UUID getPublicId() { return publicId; }
    @SuppressWarnings("NullAway")
    public User getAuthor() { return author; }
    public @Nullable Party getParty() { return party; }
    public @Nullable Post getPost() { return post; }
    public @Nullable Comment getParent() { return parent; }
    public String getText() { return text; }
    public int getReplyCount() { return replyCount; }
    public @Nullable Instant getEditedAt() { return editedAt; }
    public @Nullable Instant getDeletedAt() { return deletedAt; }
    public boolean isDeletedByModerator() { return deletedByModerator; }
}
