package com.findparty.api.repository.party;

import com.findparty.api.model.party.Party;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Fragmento customizado do PartyRepository para a busca dinâmica (filtros + geo). */
public interface PartySearchRepository {

    Page<PartyHit> search(PartySearchCriteria criteria, Pageable pageable);

    /** Festa encontrada + distância (metros) até o ponto da busca, quando houver ponto. */
    record PartyHit(Party party, @Nullable Double distanceMeters) {
    }
}
