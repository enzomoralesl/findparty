package com.findparty.api.service.interaction;

import java.util.UUID;

import com.findparty.api.dto.response.party.LikeResponse;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.interaction.PartyLikeRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.party.PartyLookup;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Like idempotente: o contador só muda quando a linha foi realmente inserida/removida. */
@Service
public class PartyLikeService {

    private final PartyLikeRepository likes;
    private final PartyRepository parties;
    private final PartyLookup lookup;
    private final ApplicationEventPublisher events;

    public PartyLikeService(PartyLikeRepository likes, PartyRepository parties, PartyLookup lookup,
                            ApplicationEventPublisher events) {
        this.likes = likes;
        this.parties = parties;
        this.lookup = lookup;
        this.events = events;
    }

    @Transactional
    public LikeResponse like(User me, UUID partyId) {
        Party party = lookup.requirePublic(partyId);
        if (likes.insertIfAbsent(me.getId(), party.getId()) == 1) {
            parties.incrementLikes(party.getId(), 1);
            events.publishEvent(new DomainEvent.PartyLiked(me.getId(), party.getId()));
        }
        return new LikeResponse(true, parties.currentLikeCount(party.getId()));
    }

    @Transactional
    public LikeResponse unlike(User me, UUID partyId) {
        Party party = lookup.requirePublic(partyId);
        if (likes.deleteByPair(me.getId(), party.getId()) == 1) {
            parties.incrementLikes(party.getId(), -1);
            events.publishEvent(new DomainEvent.PartyUnliked(me.getId(), party.getId()));
        }
        return new LikeResponse(false, parties.currentLikeCount(party.getId()));
    }
}
