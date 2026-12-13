package com.findparty.api.security;

import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.model.venue.Venue;
import org.springframework.stereotype.Component;

/**
 * Poderes de organizador. Todos exigem as duas coisas ao mesmo tempo: o papel ORGANIZER ativo e ser o dono
 * do recurso. ADMIN tem acesso total.
 *
 * <p>Quem é rebaixado perde todos os poderes de uma vez: as festas e os locais dele ficam somente leitura e
 * passam a ser geridos por ADMIN. Se voltar a ser ORGANIZER, recupera os poderes sobre os mesmos recursos,
 * porque a posse não muda.
 */
@Component
public class OrganizerPolicy {

    /** Pode criar festas e locais e reivindicar festas importadas. */
    public boolean hasOrganizerRole(User user) {
        return user.isOrganizerOrAdmin();
    }

    /** Dono da festa que ainda tem o papel ORGANIZER. */
    public boolean isActingOrganizer(User user, Party party) {
        return user.getRole() == Role.ORGANIZER && party.isOwnedBy(user.getId());
    }

    /** Editar, publicar, adiar, remarcar, repetir, cancelar e excluir rascunho. */
    public boolean canManageParty(User user, Party party) {
        return user.isAdmin() || isActingOrganizer(user, party);
    }

    public void requireCanManageParty(User user, Party party) {
        if (canManageParty(user, party)) {
            return;
        }
        if (party.isOwnedBy(user.getId())) {
            throw new ForbiddenActionException("organizer-role-required",
                    "Você não tem mais o papel de organizador; esta festa agora é gerida pela administração");
        }
        throw new ForbiddenActionException(party.isImported() && party.getOrganizer() == null
                ? "Festas importadas sem organizador só podem ser alteradas por um administrador"
                : "Só o organizador da festa ou um administrador pode alterá-la");
    }

    /**
     * Rascunhos e festas removidas pela moderação: o dono continua vendo (somente leitura, mesmo rebaixado)
     * e ADMIN também.
     */
    public boolean canSeeHidden(User user, Party party) {
        return user.isAdmin() || party.isOwnedBy(user.getId());
    }

    /** Quem cadastrou o local e ainda é ORGANIZER, ou ADMIN. Local importado, só ADMIN. */
    public boolean canManageVenue(User user, Venue venue) {
        return user.isAdmin() || (user.getRole() == Role.ORGANIZER && venue.isCreatedBy(user.getId()));
    }

    public void requireCanManageVenue(User user, Venue venue) {
        if (canManageVenue(user, venue)) {
            return;
        }
        throw new ForbiddenActionException(venue.isCreatedBy(user.getId())
                ? "Você não tem mais o papel de organizador; este local agora é gerido pela administração"
                : "Só quem cadastrou o local ou um administrador pode alterá-lo");
    }

    /** Responder às avaliações da festa. */
    public boolean canReplyToRatings(User user, Party party) {
        return canManageParty(user, party);
    }

    /** Remover comentários e posts da festa. */
    public boolean canModerateContent(User user, Party party) {
        return canManageParty(user, party);
    }

    /** Ver a lista completa de quem vai, sem o filtro de privacidade de cada pessoa. */
    public boolean seesAllAttendees(User user, Party party) {
        return canManageParty(user, party);
    }
}
