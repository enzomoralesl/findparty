package com.findparty.api.service.rating;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.request.rating.RatingReplyRequest;
import com.findparty.api.dto.request.rating.RatingRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.rating.RatingResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.RatingMapper;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.rating.Rating;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.security.AccountStatePolicy;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.ContentVisibilityPolicy;
import com.findparty.api.security.ContentVisibilityPolicy.Viewer;
import com.findparty.api.security.OrganizerPolicy;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.interaction.AttendanceService;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.service.user.EmailVerificationPolicy;
import com.findparty.api.service.user.UserService;
import com.findparty.api.util.TextUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Avaliação 1–5 (uma por usuário por festa, editável). Regras:
 * <ul>
 *   <li>só depois do término, até {@code app.rating.window} (60 dias), e só para quem marcou "fui";</li>
 *   <li>o organizador não avalia a própria festa;</li>
 *   <li>quem foi bloqueado pelo organizador continua podendo avaliar: o bloqueio não esconde críticas;</li>
 *   <li>quem gere a festa (OrganizerPolicy) pode publicar uma resposta a cada avaliação, inclusive às de
 *       usuários que ele bloqueou. Se o autor edita a avaliação depois, a resposta continua, marcada como
 *       desatualizada, e quem respondeu é avisado; editar a resposta limpa a marcação;</li>
 *   <li>as avaliações de contas banidas ficam ocultas e fora da média enquanto durar o banimento.</li>
 * </ul>
 * Soma e contagem na festa são ajustadas atomicamente (a média é derivada).
 */
@Service
public class RatingService {

    static final String AUDIT_TARGET = "RATING";

    private final RatingRepository ratings;
    private final PartyRepository parties;
    private final PartyLookup lookup;
    private final AttendanceService attendanceService;
    private final UserService userService;
    private final CurrentUserService currentUser;
    private final EmailVerificationPolicy emailPolicy;
    private final OrganizerPolicy organizers;
    private final ContentVisibilityPolicy visibility;
    private final AccountStatePolicy accounts;
    private final AuditService audit;
    private final RatingMapper mapper;
    private final ApplicationEventPublisher events;
    private final AppProperties props;
    private final Clock clock;

    public RatingService(RatingRepository ratings, PartyRepository parties, PartyLookup lookup,
                         AttendanceService attendanceService, UserService userService, CurrentUserService currentUser,
                         EmailVerificationPolicy emailPolicy, OrganizerPolicy organizers,
                         ContentVisibilityPolicy visibility, AccountStatePolicy accounts, AuditService audit,
                         RatingMapper mapper, ApplicationEventPublisher events, AppProperties props, Clock clock) {
        this.ratings = ratings;
        this.parties = parties;
        this.lookup = lookup;
        this.attendanceService = attendanceService;
        this.userService = userService;
        this.currentUser = currentUser;
        this.emailPolicy = emailPolicy;
        this.organizers = organizers;
        this.visibility = visibility;
        this.accounts = accounts;
        this.audit = audit;
        this.mapper = mapper;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    /** Cria ou edita a avaliação do usuário. */
    @Transactional
    public Result upsert(AuthenticatedUser principal, UUID partyId, RatingRequest req) {
        User me = currentUser.require(principal);
        emailPolicy.requireVerified(me);
        Party party = lookup.requirePublic(partyId);
        if (party.isOwnedBy(me.getId())) {
            throw new ForbiddenActionException("own-party", "O organizador não pode avaliar a própria festa");
        }
        if (party.getStatus().didNotHappen()) {
            throw new BusinessRuleException("party-did-not-happen",
                    "Festas canceladas, adiadas ou suspensas não podem ser avaliadas");
        }
        Instant now = clock.instant();
        if (!party.hasEnded(now)) {
            throw new BusinessRuleException("party-not-ended", "Só é possível avaliar depois do término da festa");
        }
        if (now.isAfter(party.getEndsAt().plus(props.rating().window()))) {
            throw new BusinessRuleException("rating-window-closed",
                    "O prazo para avaliar é de " + props.rating().window().toDays() + " dias após a festa");
        }
        if (!attendanceService.hasAttended(me.getId(), party.getId())) {
            throw new BusinessRuleException("attendance-required", "Marque que você foi à festa antes de avaliar");
        }
        String text = TextUtils.blankToNull(req.text());
        var existing = ratings.findByUserIdAndPartyId(me.getId(), party.getId());
        if (existing.isPresent()) {
            Rating rating = existing.get();
            int delta = req.score() - rating.getScore();
            boolean replyBecameOutdated = rating.update(req.score(), text);
            if (delta != 0) {
                parties.adjustRatings(party.getId(), delta, 0);
            }
            if (replyBecameOutdated) {
                events.publishEvent(new DomainEvent.RatingEdited(me.getId(), party.getId(), rating.getId()));
            }
            return new Result(mapper.toResponse(rating), false);
        }
        Rating rating = ratings.save(new Rating(me, party, req.score(), text));
        parties.adjustRatings(party.getId(), req.score(), 1);
        events.publishEvent(new DomainEvent.PartyRated(me.getId(), party.getId(), rating.getId()));
        return new Result(mapper.toResponse(rating), true);
    }

    @Transactional
    public void deleteMine(AuthenticatedUser principal, UUID partyId) {
        User me = currentUser.require(principal);
        Party party = lookup.requirePublic(partyId);
        ratings.findByUserIdAndPartyId(me.getId(), party.getId()).ifPresent(this::delete);
    }

    @Transactional
    public void adminDelete(AuthenticatedUser principal, UUID ratingId) {
        User admin = currentUser.require(principal);
        Rating rating = ratings.findByPublicId(ratingId).orElseThrow(() -> new NotFoundException("Avaliação"));
        audit.record(admin, ModerationActionType.RATING_REMOVED, AUDIT_TARGET, rating.getPublicId(),
                "festa " + rating.getParty().getPublicId());
        delete(rating);
    }

    /** Remoção decidida numa denúncia (uso interno do ReportService). Retorna false se já não existia. */
    @Transactional
    public boolean removeByModeration(UUID ratingId) {
        return ratings.findByPublicId(ratingId).map(rating -> {
            delete(rating);
            return true;
        }).orElse(false);
    }

    /** Resposta pública de quem gere a festa a uma avaliação. Repetir substitui a anterior. */
    @Transactional
    public RatingResponse reply(AuthenticatedUser principal, UUID partyId, UUID ratingId, RatingReplyRequest req) {
        User me = currentUser.require(principal);
        Rating rating = requireInParty(partyId, ratingId, me);
        requireCanReply(me, rating.getParty());
        rating.reply(req.text().strip(), clock.instant());
        events.publishEvent(new DomainEvent.RatingReplied(me.getId(), rating.getParty().getId(), rating.getUser().getId()));
        return mapper.toResponse(rating);
    }

    @Transactional
    public void deleteReply(AuthenticatedUser principal, UUID partyId, UUID ratingId) {
        User me = currentUser.require(principal);
        Rating rating = requireInParty(partyId, ratingId, me);
        requireCanReply(me, rating.getParty());
        rating.clearReply();
    }

    @Transactional(readOnly = true)
    public PageResponse<RatingResponse> listForParty(UUID partyId, String sort,
                                                     @Nullable AuthenticatedUser viewerPrincipal, Pageable pageable) {
        // mesmo padrão do sort de /parties: valor desconhecido é 400, não uma ordem padrão silenciosa
        Sort order = switch (sort) {
            case "createdAt" -> Sort.by(Sort.Direction.DESC, "createdAt");
            case "score" -> Sort.by(Sort.Order.desc("score"), Sort.Order.desc("createdAt"));
            default -> throw new BadRequestException("invalid-sort", "sort aceita: createdAt, score");
        };
        Party party = lookup.requirePublic(partyId);
        Viewer viewer = visibility.viewerOf(currentUser.optional(viewerPrincipal).orElse(null));
        return PageResponse.of(ratings.findVisibleByPartyId(party.getId(), viewer.seesBanned(), viewer.blockFilterId(),
                        PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), order)),
                r -> mapper.toResponse(r, visibility.isHiddenByBlock(r.getUser(), viewer)));
    }

    /** Avaliações feitas por um usuário. Em conta privada, só para os seguidores aprovados. */
    @Transactional(readOnly = true)
    public PageResponse<RatingResponse> listForUsername(String username, @Nullable AuthenticatedUser viewerPrincipal,
                                                        Pageable pageable) {
        User viewerUser = currentUser.optional(viewerPrincipal).orElse(null);
        User user = userService.requireVisibleByUsername(username, viewerUser);
        visibility.requireCanSeeProfileLists(user, viewerUser);
        boolean hiddenByBlock = visibility.isHiddenByBlock(user, visibility.viewerOf(viewerUser));
        return PageResponse.of(ratings.findVisibleByUserId(user.getId(),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                        Sort.by(Sort.Direction.DESC, "createdAt"))), r -> mapper.toResponse(r, hiddenByBlock));
    }

    private Rating requireInParty(UUID partyId, UUID ratingId, User viewer) {
        return ratings.findByPublicId(ratingId)
                .filter(r -> r.getParty().getPublicId().equals(partyId) && r.getParty().getStatus().isPublic())
                .filter(r -> accounts.isContentVisibleTo(r.getUser(), viewer))
                .orElseThrow(() -> new NotFoundException("Avaliação"));
    }

    private void requireCanReply(User me, Party party) {
        if (!organizers.canReplyToRatings(me, party)) {
            throw new ForbiddenActionException("Só o organizador da festa pode responder às avaliações");
        }
    }

    /** A avaliação de uma conta banida já está fora da média: não é descontada de novo. */
    private void delete(Rating rating) {
        Long partyId = rating.getParty().getId();
        if (accounts.countsTowardRatings(rating.getUser())) {
            parties.adjustRatings(partyId, -rating.getScore(), -1);
        }
        ratings.delete(rating);
        events.publishEvent(new DomainEvent.PartyRatingRemoved(rating.getUser().getId(), partyId, rating.getId()));
    }

    public record Result(RatingResponse rating, boolean created) {
    }
}
