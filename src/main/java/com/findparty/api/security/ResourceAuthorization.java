package com.findparty.api.security;

import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.user.User;
import org.springframework.stereotype.Component;

/**
 * Regras de autorização por dono do recurso. Ficam centralizadas aqui e são chamadas pelos services
 * (testáveis com testes unitários, sem SpEL).
 */
@Component
public class ResourceAuthorization {

    /** Festas manuais: dono ou ADMIN. Festas importadas: só ADMIN. */
    public boolean canEditParty(User user, Party party) {
        if (user.isAdmin()) {
            return true;
        }
        return !party.isImported() && party.isOwnedBy(user.getId());
    }

    public void requireCanEditParty(User user, Party party) {
        if (!canEditParty(user, party)) {
            throw new ForbiddenActionException(party.isImported()
                    ? "Festas importadas só podem ser editadas por um administrador"
                    : "Só o organizador da festa ou um administrador pode alterá-la");
        }
    }

    /** Rascunhos só são visíveis para o dono e para ADMIN. */
    public boolean canSeeDraft(User user, Party party) {
        return user.isAdmin() || party.isOwnedBy(user.getId());
    }

    public boolean isPartyOrganizer(User user, Party party) {
        return party.isOwnedBy(user.getId());
    }

    /** Autor do post, organizador da festa ou ADMIN. */
    public void requireCanDeletePost(User user, Post post) {
        boolean allowed = user.isAdmin()
                || post.getAuthor().getId().equals(user.getId())
                || isPartyOrganizer(user, post.getParty());
        if (!allowed) {
            throw new ForbiddenActionException("Você não pode remover este post");
        }
    }

    public void requireAuthor(User user, Long authorId, String what) {
        if (!authorId.equals(user.getId())) {
            throw new ForbiddenActionException("Só o autor pode editar " + what);
        }
    }

    /** Autor, organizador da festa (inclusive em comentários de posts da festa) ou ADMIN. */
    public boolean canDeleteComment(User user, Comment comment) {
        return user.isAdmin()
                || comment.getAuthor().getId().equals(user.getId())
                || isPartyOrganizer(user, comment.targetParty());
    }
}
