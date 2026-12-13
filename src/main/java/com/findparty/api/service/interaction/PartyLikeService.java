package com.findparty.api.service.interaction;

import java.util.UUID;

import com.findparty.api.dto.response.party.LikeResponse;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.interaction.PartyLikeRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.service.user.CurrentUserService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Like: sinal público de que a pessoa gostou da festa. Conta para a popularidade e para "em alta" e aparece
 * no feed de quem a segue. (O favorito é a lista particular de festas guardadas; ver FavoriteService.)
 * Idempotente: o contador só muda quando a linha foi realmente inserida ou removida.
 */
@Service
public class PartyLikeService {

    private final PartyLikeRepository likes;
    private final PartyRepository parties;
    private final PartyLookup lookup;
    private final CurrentUserService currentUser;
    private final ApplicationEventPublisher events;

    public PartyLikeService(PartyLikeRepository likes, PartyRepository parties, PartyLookup lookup,
                            CurrentUserService currentUser, ApplicationEventPublisher events) {
        this.likes = likes;
        this.parties = parties;
        this.lookup = lookup;
        this.currentUser = currentUser;
        this.events = events;
    }

    @Transactional
    public LikeResponse like(AuthenticatedUser principal, UUID partyId) {
        User me = currentUser.require(principal);
        Party party = lookup.requirePublic(partyId);
        if (likes.insertIfAbsent(me.getId(), party.getId()) == 1) {
            parties.incrementLikes(party.getId(), 1);
            events.publishEvent(new DomainEvent.PartyLiked(me.getId(), party.getId()));
        }
        return new LikeResponse(true, parties.currentLikeCount(party.getId()));
    }

    @Transactional
    public LikeResponse unlike(AuthenticatedUser principal, UUID partyId) {
        User me = currentUser.require(principal);
        Party party = lookup.requirePublic(partyId);
        if (likes.deleteByPair(me.getId(), party.getId()) == 1) {
            parties.incrementLikes(party.getId(), -1);
            events.publishEvent(new DomainEvent.PartyUnliked(me.getId(), party.getId()));
        }
        return new LikeResponse(false, parties.currentLikeCount(party.getId()));
    }
}
