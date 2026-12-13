package com.findparty.api.model.mention;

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

import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.user.User;
import org.jspecify.annotations.Nullable;

/**
 * Menção a um usuário ({@code @username}) num comentário ou num post. {@code handle} é como a pessoa foi escrita
 * no texto (sem @, em minúsculas); o perfil é aberto pelo username atual do mencionado.
 */
@Entity
@Table(name = "mentions")
public class Mention {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "comment_id")
    private @Nullable Comment comment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "post_id")
    private @Nullable Post post;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mentioned_user_id")
    private @Nullable User mentionedUser;

    @Column(nullable = false)
    private String handle = "";

    @Column(nullable = false, insertable = false, updatable = false)
    private @Nullable Instant createdAt;

    protected Mention() {
    }

    public static Mention inComment(Comment comment, User mentioned, String handle) {
        Mention m = new Mention();
        m.comment = comment;
        m.mentionedUser = mentioned;
        m.handle = handle;
        return m;
    }

    public static Mention inPost(Post post, User mentioned, String handle) {
        Mention m = new Mention();
        m.post = post;
        m.mentionedUser = mentioned;
        m.handle = handle;
        return m;
    }

    /** O texto passou a escrever a mesma pessoa de outro jeito (ela trocou de username). */
    public void changeHandle(String newHandle) {
        this.handle = newHandle;
    }

    @SuppressWarnings("NullAway")
    public Long getId() { return id; }
    public @Nullable Comment getComment() { return comment; }
    public @Nullable Post getPost() { return post; }
    @SuppressWarnings("NullAway")
    public User getMentionedUser() { return mentionedUser; }
    public String getHandle() { return handle; }
    public @Nullable Instant getCreatedAt() { return createdAt; }
}
