package com.findparty.api.model.rating;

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
import com.findparty.api.model.user.User;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "ratings")
public class Rating extends BaseEntity {

    @Column(nullable = false, unique = true, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private @Nullable User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id")
    private @Nullable Party party;

    @Column(nullable = false)
    private short score;

    private @Nullable String text;

    /** Resposta pública do organizador da festa. */
    private @Nullable String replyText;

    private @Nullable Instant repliedAt;

    /** A avaliação foi editada depois da resposta: ela se refere à versão anterior. */
    private boolean replyOutdated;

    protected Rating() {
    }

    public Rating(User user, Party party, int score, @Nullable String text) {
        this.user = user;
        this.party = party;
        this.score = (short) score;
        this.text = text;
    }

    /**
     * Edita a avaliação. Se já havia resposta do organizador e a nota ou o texto mudaram, a resposta fica
     * marcada como desatualizada. Retorna {@code true} quando esta edição foi a que a desatualizou.
     */
    public boolean update(int score, @Nullable String text) {
        boolean changed = this.score != (short) score || !java.util.Objects.equals(this.text, text);
        this.score = (short) score;
        this.text = text;
        if (changed && replyText != null && !replyOutdated) {
            this.replyOutdated = true;
            return true;
        }
        return false;
    }

    /** Publicar ou editar a resposta a deixa em dia com a versão atual da avaliação. */
    public void reply(String text, Instant now) {
        this.replyText = text;
        this.repliedAt = now;
        this.replyOutdated = false;
    }

    public void clearReply() {
        this.replyText = null;
        this.repliedAt = null;
        this.replyOutdated = false;
    }

    public UUID getPublicId() { return publicId; }
    @SuppressWarnings("NullAway")
    public User getUser() { return user; }
    @SuppressWarnings("NullAway")
    public Party getParty() { return party; }
    public int getScore() { return score; }
    public @Nullable String getText() { return text; }
    public @Nullable String getReplyText() { return replyText; }
    public @Nullable Instant getRepliedAt() { return repliedAt; }
    public boolean isReplyOutdated() { return replyOutdated; }
}
