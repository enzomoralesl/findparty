package com.findparty.api.service.party;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.findparty.api.exception.GoneException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.security.OrganizerPolicy;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Busca de festa por id público, com a visibilidade num lugar só.
 * <ul>
 *   <li>RASCUNHO: só existe para o dono e para ADMIN; para os demais, 404.</li>
 *   <li>REMOVIDA (retirada do ar pela moderação): para o dono e ADMIN continua acessível; para os demais,
 *       <b>410 Gone</b>, sem o motivo da moderação.</li>
 *   <li>Os outros status (inclusive CANCELADA, ADIADA e SUSPENSA) são públicos, com o status visível.</li>
 * </ul>
 */
@Component
public class PartyLookup {

    private final PartyRepository parties;
    private final OrganizerPolicy organizers;

    public PartyLookup(PartyRepository parties, OrganizerPolicy organizers) {
        this.parties = parties;
        this.organizers = organizers;
    }

    public Party requireVisible(UUID publicId, @Nullable User viewer) {
        Party party = parties.findByPublicId(publicId).orElseThrow(PartyLookup::notFound);
        if (!party.getStatus().isPublic() && (viewer == null || !organizers.canSeeHidden(viewer, party))) {
            throw hidden(party);
        }
        return party;
    }

    /** Para interações (like, favorito, comentário...): nunca em rascunho nem em festa removida. */
    public Party requirePublic(UUID publicId) {
        Party party = parties.findByPublicId(publicId).orElseThrow(PartyLookup::notFound);
        if (!party.getStatus().isPublic()) {
            throw hidden(party);
        }
        return party;
    }

    /** Sem checagem de visibilidade: quem chama confere a permissão em seguida (OrganizerPolicy). */
    public Party requireAny(UUID publicId) {
        return parties.findByPublicId(publicId).orElseThrow(PartyLookup::notFound);
    }

    /** Várias festas de uma vez, sem checagem de visibilidade (fila de moderação). */
    public List<Party> findAll(Collection<UUID> publicIds) {
        return parties.findByPublicIdIn(publicIds);
    }

    private static RuntimeException hidden(Party party) {
        return party.getStatus() == PartyStatus.REMOVIDA
                ? new GoneException("party-removed", "Esta festa foi removida e não está mais disponível")
                : notFound();
    }

    private static NotFoundException notFound() {
        return new NotFoundException("Festa");
    }
}
