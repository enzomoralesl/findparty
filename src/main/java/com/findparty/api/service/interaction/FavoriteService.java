package com.findparty.api.service.interaction;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.FavoriteResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.mapper.PartyMapper;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.interaction.FavoriteRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.service.user.CurrentUserService;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Favorito: lista particular de festas guardadas para ver depois. Só o próprio usuário vê a lista; não
 * aparece no feed. Quem favoritou recebe os mesmos avisos de quem marcou "vou": mudança de data ou de local,
 * adiamento, cancelamento, suspensão, retomada e remoção pela moderação.
 */
@Service
public class FavoriteService {

    private final FavoriteRepository favorites;
    private final PartyRepository parties;
    private final PartyLookup lookup;
    private final CurrentUserService currentUser;
    private final PartyMapper mapper;
    private final Clock clock;

    public FavoriteService(FavoriteRepository favorites, PartyRepository parties, PartyLookup lookup,
                           CurrentUserService currentUser, PartyMapper mapper, Clock clock) {
        this.favorites = favorites;
        this.parties = parties;
        this.lookup = lookup;
        this.currentUser = currentUser;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional
    public FavoriteResponse add(AuthenticatedUser principal, UUID partyId) {
        User me = currentUser.require(principal);
        Party party = lookup.requirePublic(partyId);
        if (favorites.insertIfAbsent(me.getId(), party.getId()) == 1) {
            parties.incrementFavorites(party.getId(), 1);
        }
        return new FavoriteResponse(true, parties.currentFavoriteCount(party.getId()));
    }

    @Transactional
    public FavoriteResponse remove(AuthenticatedUser principal, UUID partyId) {
        User me = currentUser.require(principal);
        Party party = lookup.requirePublic(partyId);
        if (favorites.deleteByPair(me.getId(), party.getId()) == 1) {
            parties.incrementFavorites(party.getId(), -1);
        }
        return new FavoriteResponse(false, parties.currentFavoriteCount(party.getId()));
    }

    /** {@code when}: upcoming (padrão), past ou all. */
    @Transactional(readOnly = true)
    public PageResponse<PartySummaryResponse> mine(AuthenticatedUser principal, @Nullable String when, Pageable pageable) {
        User me = currentUser.require(principal);
        Instant now = clock.instant();
        Page<Party> result = switch (when == null ? "upcoming" : when) {
            case "upcoming" -> favorites.findUpcoming(me.getId(), now, pageable);
            case "past" -> favorites.findPast(me.getId(), now, pageable);
            case "all" -> favorites.findAllForUser(me.getId(), pageable);
            default -> throw new BadRequestException("invalid-filter", "when aceita: upcoming, past, all");
        };
        return PageResponse.of(result, p -> mapper.toSummary(p));
    }
}
