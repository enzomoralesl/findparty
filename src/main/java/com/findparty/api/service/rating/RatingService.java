package com.findparty.api.service.rating;

import java.time.Clock;
import java.util.UUID;

import com.findparty.api.dto.request.rating.RatingRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.rating.RatingResponse;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.RatingMapper;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.rating.Rating;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.interaction.AttendanceService;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.util.TextUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Avaliação 1–5 (uma por usuário por festa, editável). Só depois do término e só para quem marcou "fui".
 * Soma e contagem na festa são ajustadas atomicamente (a média é derivada).
 */
@Service
public class RatingService {

    private final RatingRepository ratings;
    private final PartyRepository parties;
    private final UserRepository users;
    private final PartyLookup lookup;
    private final AttendanceService attendanceService;
    private final RatingMapper mapper;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public RatingService(RatingRepository ratings, PartyRepository parties, UserRepository users, PartyLookup lookup,
                         AttendanceService attendanceService, RatingMapper mapper,
                         ApplicationEventPublisher events, Clock clock) {
        this.ratings = ratings;
        this.parties = parties;
        this.users = users;
        this.lookup = lookup;
        this.attendanceService = attendanceService;
        this.mapper = mapper;
        this.events = events;
        this.clock = clock;
    }

    /** Cria ou edita a avaliação do usuário. */
    @Transactional
    public Result upsert(User me, UUID partyId, RatingRequest req) {
        Party party = lookup.requirePublic(partyId);
        if (party.getStatus() == PartyStatus.CANCELADA) {
            throw new BusinessRuleException("party-cancelled", "Festas canceladas não podem ser avaliadas");
        }
        if (!party.hasEnded(clock.instant())) {
            throw new BusinessRuleException("party-not-ended", "Só é possível avaliar depois do término da festa");
        }
        if (!attendanceService.hasAttended(me.getId(), party.getId())) {
            throw new BusinessRuleException("attendance-required", "Marque que você foi à festa antes de avaliar");
        }
        String text = TextUtils.blankToNull(req.text());
        var existing = ratings.findByUserIdAndPartyId(me.getId(), party.getId());
        if (existing.isPresent()) {
            Rating rating = existing.get();
            int delta = req.score() - rating.getScore();
            rating.update(req.score(), text);
            if (delta != 0) {
                parties.adjustRatings(party.getId(), delta, 0);
            }
            return new Result(mapper.toResponse(rating), false);
        }
        Rating rating = ratings.save(new Rating(users.getReferenceById(me.getId()), party, req.score(), text));
        parties.adjustRatings(party.getId(), req.score(), 1);
        events.publishEvent(new DomainEvent.PartyRated(me.getId(), party.getId(), rating.getId()));
        return new Result(mapper.toResponse(rating), true);
    }

    @Transactional
    public void deleteMine(User me, UUID partyId) {
        Party party = lookup.requirePublic(partyId);
        ratings.findByUserIdAndPartyId(me.getId(), party.getId()).ifPresent(this::delete);
    }

    @Transactional
    public void adminDelete(Long ratingId) {
        delete(ratings.findById(ratingId).orElseThrow(() -> new NotFoundException("Avaliação")));
    }

    @Transactional(readOnly = true)
    public PageResponse<RatingResponse> listForParty(UUID partyId, String sort, Pageable pageable) {
        Party party = lookup.requirePublic(partyId);
        Sort order = "score".equals(sort)
                ? Sort.by(Sort.Order.desc("score"), Sort.Order.desc("createdAt"))
                : Sort.by(Sort.Direction.DESC, "createdAt");
        return PageResponse.of(ratings.findByPartyId(party.getId(),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), order)), mapper::toResponse);
    }

    @Transactional(readOnly = true)
    public PageResponse<RatingResponse> listForUser(User user, Pageable pageable) {
        return PageResponse.of(ratings.findByUserId(user.getId(),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                        Sort.by(Sort.Direction.DESC, "createdAt"))), mapper::toResponse);
    }

    private void delete(Rating rating) {
        Long partyId = rating.getParty().getId();
        parties.adjustRatings(partyId, -rating.getScore(), -1);
        ratings.delete(rating);
        events.publishEvent(new DomainEvent.PartyRatingRemoved(rating.getUser().getId(), partyId, rating.getId()));
    }

    public record Result(RatingResponse rating, boolean created) {
    }
}
