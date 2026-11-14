package com.findparty.api.model.rating;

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

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private @Nullable User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id")
    private @Nullable Party party;

    @Column(nullable = false)
    private short score;

    private @Nullable String text;

    protected Rating() {
    }

    public Rating(User user, Party party, int score, @Nullable String text) {
        this.user = user;
        this.party = party;
        this.score = (short) score;
        this.text = text;
    }

    public void update(int score, @Nullable String text) {
        this.score = (short) score;
        this.text = text;
    }

    @SuppressWarnings("NullAway")
    public User getUser() { return user; }
    @SuppressWarnings("NullAway")
    public Party getParty() { return party; }
    public int getScore() { return score; }
    public @Nullable String getText() { return text; }
}
