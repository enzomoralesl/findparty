package com.findparty.api.service.party;

import java.util.UUID;

import com.findparty.api.exception.NotFoundException;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.security.ResourceAuthorization;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Busca de festas por id público respeitando visibilidade: rascunhos só existem para o dono/ADMIN
 * (para os demais, 404 — não vaza que o rascunho existe).
 */
@Component
public class PartyLookup {

    private final PartyRepository parties;
    private final ResourceAuthorization authz;

    public PartyLookup(PartyRepository parties, ResourceAuthorization authz) {
        this.parties = parties;
        this.authz = authz;
    }

    public Party requireVisible(UUID publicId, @Nullable User viewer) {
        Party party = parties.findByPublicId(publicId).orElseThrow(PartyLookup::notFound);
        if (party.getStatus() == PartyStatus.RASCUNHO && (viewer == null || !authz.canSeeDraft(viewer, party))) {
            throw notFound();
        }
        return party;
    }

    /** Para interações (like, favorito, comentário...): nunca em rascunho. */
    public Party requirePublic(UUID publicId) {
        Party party = parties.findByPublicId(publicId).orElseThrow(PartyLookup::notFound);
        if (!party.getStatus().isPublic()) {
            throw notFound();
        }
        return party;
    }

    public Party requireAny(UUID publicId) {
        return parties.findByPublicId(publicId).orElseThrow(PartyLookup::notFound);
    }

    private static NotFoundException notFound() {
        return new NotFoundException("Festa");
    }
}
