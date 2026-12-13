package com.findparty.api.security;

import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.user.User;
import org.springframework.stereotype.Component;

/**
 * Quem edita e quem remove comentários e posts. Só o autor edita. Remove o autor, quem modera a festa
 * (organizador em exercício, ver {@link OrganizerPolicy}) ou ADMIN.
 */
@Component
public class ContentModerationPolicy {

    private final OrganizerPolicy organizers;

    public ContentModerationPolicy(OrganizerPolicy organizers) {
        this.organizers = organizers;
    }

    public boolean isAuthor(User user, User author) {
        return author.getId().equals(user.getId());
    }

    public void requireAuthor(User user, User author, String what) {
        if (!isAuthor(user, author)) {
            throw new ForbiddenActionException("Só o autor pode editar " + what);
        }
    }

    /** Autor, quem modera a festa (inclusive em comentários de posts da festa) ou ADMIN. */
    public boolean canDeleteComment(User user, Comment comment) {
        return isAuthor(user, comment.getAuthor()) || organizers.canModerateContent(user, comment.targetParty());
    }

    public void requireCanDeleteComment(User user, Comment comment) {
        if (!canDeleteComment(user, comment)) {
            throw new ForbiddenActionException("Você não pode remover este comentário");
        }
    }

    public boolean canDeletePost(User user, Post post) {
        return isAuthor(user, post.getAuthor()) || organizers.canModerateContent(user, post.getParty());
    }

    public void requireCanDeletePost(User user, Post post) {
        if (!canDeletePost(user, post)) {
            throw new ForbiddenActionException("Você não pode remover este post");
        }
    }
}
