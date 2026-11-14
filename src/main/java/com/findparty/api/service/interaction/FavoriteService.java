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
import com.findparty.api.service.party.PartyLookup;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FavoriteService {

    private final FavoriteRepository favorites;
    private final PartyRepository parties;
    private final PartyLookup lookup;
    private final PartyMapper mapper;
    private final Clock clock;

    public FavoriteService(FavoriteRepository favorites, PartyRepository parties, PartyLookup lookup,
                           PartyMapper mapper, Clock clock) {
        this.favorites = favorites;
        this.parties = parties;
        this.lookup = lookup;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional
    public FavoriteResponse add(User me, UUID partyId) {
        Party party = lookup.requirePublic(partyId);
        if (favorites.insertIfAbsent(me.getId(), party.getId()) == 1) {
            parties.incrementFavorites(party.getId(), 1);
        }
        return new FavoriteResponse(true, parties.currentFavoriteCount(party.getId()));
    }

    @Transactional
    public FavoriteResponse remove(User me, UUID partyId) {
        Party party = lookup.requirePublic(partyId);
        if (favorites.deleteByPair(me.getId(), party.getId()) == 1) {
            parties.incrementFavorites(party.getId(), -1);
        }
        return new FavoriteResponse(false, parties.currentFavoriteCount(party.getId()));
    }

    /** {@code when}: upcoming (padrão), past ou all. */
    @Transactional(readOnly = true)
    public PageResponse<PartySummaryResponse> mine(User me, @Nullable String when, Pageable pageable) {
        Instant now = clock.instant();
        Pageable page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        Page<Party> result = switch (when == null ? "upcoming" : when) {
            case "upcoming" -> favorites.findUpcoming(me.getId(), now, page);
            case "past" -> favorites.findPast(me.getId(), now, page);
            case "all" -> favorites.findAllForUser(me.getId(), page);
            default -> throw new BadRequestException("invalid-filter", "when aceita: upcoming, past, all");
        };
        return PageResponse.of(result, p -> mapper.toSummary(p));
    }
}
