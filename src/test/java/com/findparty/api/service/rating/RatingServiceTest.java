package com.findparty.api.service.rating;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.dto.request.rating.RatingReplyRequest;
import com.findparty.api.dto.request.rating.RatingRequest;
import com.findparty.api.dto.response.rating.RatingResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.RatingMapper;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.rating.Rating;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.security.AccountStatePolicy;
import com.findparty.api.security.OrganizerPolicy;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.interaction.AttendanceService;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.service.user.EmailVerificationPolicy;
import com.findparty.api.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.banned;
import static com.findparty.api.support.TestFixtures.currentUser;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.principal;
import static com.findparty.api.support.TestFixtures.props;
import static com.findparty.api.support.TestFixtures.user;
import static com.findparty.api.support.TestFixtures.visibility;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RatingServiceTest {

    @Mock RatingRepository ratings;
    @Mock PartyRepository parties;
    @Mock PartyLookup lookup;
    @Mock UserBlockRepository blocks;
    @Mock FollowRepository follows;
    @Mock AttendanceService attendanceService;
    @Mock UserService userService;
    @Mock EmailVerificationPolicy emailPolicy;
    @Mock AuditService audit;
    @Mock RatingMapper mapper;
    @Mock ApplicationEventPublisher events;

    RatingService service;
    User me;
    User organizer;
    User stranger;
    UUID partyId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        me = user(1, "me", Role.USER);
        organizer = user(2, "org", Role.ORGANIZER);
        stranger = user(3, "stranger", Role.USER);
        service = new RatingService(ratings, parties, lookup, attendanceService, userService,
                currentUser(me, organizer, stranger), emailPolicy, new OrganizerPolicy(), visibility(blocks, follows),
                new AccountStatePolicy(), audit, mapper, events, props(), fixedClock());
    }

    /** Mesmo padrão do sort de /parties: valor desconhecido é 400, antes de qualquer consulta. */
    @Test
    void unknownSortIsRejected() {
        assertThatThrownBy(() -> service.listForParty(partyId, "nota", null,
                org.springframework.data.domain.PageRequest.of(0, 20)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("createdAt, score");
        verify(ratings, never()).findVisibleByPartyId(anyLong(), org.mockito.ArgumentMatchers.anyBoolean(), anyLong(), any());
    }

    // ---------------- resposta do organizador depois de a avaliação ser editada ----------------

    @Test
    void editingARatingThatHasAReplyMarksTheReplyAsOutdatedAndWarnsTheOrganizer() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        Rating existing = new Rating(me, past, 2, "som ruim");
        existing.assignIdForTesting(50);
        existing.reply("Trocamos o equipamento.", NOW.minus(Duration.ofHours(2)));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendanceService.hasAttended(1L, 10L)).thenReturn(true);
        when(ratings.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.of(existing));
        when(mapper.toResponse(any())).thenReturn(mock(RatingResponse.class));

        service.upsert(principal(me), partyId, new RatingRequest(3, "som melhorou"));

        assertThat(existing.isReplyOutdated()).isTrue();
        assertThat(existing.getReplyText()).isEqualTo("Trocamos o equipamento.");
        verify(events).publishEvent(new DomainEvent.RatingEdited(1L, 10L, 50L));
    }

    @Test
    void savingTheSameRatingAgainDoesNotOutdateTheReply() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        Rating existing = new Rating(me, past, 2, "som ruim");
        existing.reply("Trocamos o equipamento.", NOW.minus(Duration.ofHours(2)));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendanceService.hasAttended(1L, 10L)).thenReturn(true);
        when(ratings.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.of(existing));
        when(mapper.toResponse(any())).thenReturn(mock(RatingResponse.class));

        service.upsert(principal(me), partyId, new RatingRequest(2, "som ruim"));

        assertThat(existing.isReplyOutdated()).isFalse();
        verify(events, never()).publishEvent(any(DomainEvent.RatingEdited.class));
    }

    @Test
    void editingTheReplyClearsTheOutdatedMark() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        Rating rating = new Rating(me, past, 2, "som ruim");
        rating.reply("Trocamos o equipamento.", NOW.minus(Duration.ofHours(2)));
        rating.update(3, "melhorou");
        assertThat(rating.isReplyOutdated()).isTrue();
        when(ratings.findByPublicId(rating.getPublicId())).thenReturn(Optional.of(rating));
        when(mapper.toResponse(any())).thenReturn(mock(RatingResponse.class));

        service.reply(principal(organizer), past.getPublicId(), rating.getPublicId(),
                new RatingReplyRequest("Obrigado por voltar!"));

        assertThat(rating.isReplyOutdated()).isFalse();
    }

    // ---------------- bloqueio, rebaixamento e banimento ----------------

    @Test
    void userBlockedByTheOrganizerCanStillRateAndTheRatingCounts() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        lenient().when(blocks.existsByBlockerIdAndBlockedId(2L, 1L)).thenReturn(true);
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendanceService.hasAttended(1L, 10L)).thenReturn(true);
        when(ratings.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());
        when(ratings.save(any())).thenAnswer(inv -> {
            Rating r = inv.getArgument(0);
            r.assignIdForTesting(70);
            return r;
        });
        when(mapper.toResponse(any())).thenReturn(mock(RatingResponse.class));

        var result = service.upsert(principal(me), partyId, new RatingRequest(1, "péssima"));

        assertThat(result.created()).isTrue();
        verify(parties).adjustRatings(10L, 1, 1);
    }

    @Test
    void organizerRepliesToARatingOfAUserTheyBlocked() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        Rating rating = new Rating(me, past, 1, "péssima");
        lenient().when(blocks.existsByBlockerIdAndBlockedId(2L, 1L)).thenReturn(true);
        when(ratings.findByPublicId(rating.getPublicId())).thenReturn(Optional.of(rating));
        when(mapper.toResponse(any())).thenReturn(mock(RatingResponse.class));

        service.reply(principal(organizer), past.getPublicId(), rating.getPublicId(), new RatingReplyRequest("Sentimos muito."));

        assertThat(rating.getReplyText()).isEqualTo("Sentimos muito.");
    }

    @Test
    void demotedOrganizerCannotReplyButExistingRepliesStay() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        Rating rating = new Rating(me, past, 2, "som ruim");
        rating.reply("Trocamos o equipamento.", NOW.minus(Duration.ofHours(2)));
        organizer.setRole(Role.USER);
        when(ratings.findByPublicId(rating.getPublicId())).thenReturn(Optional.of(rating));

        assertThatThrownBy(() -> service.reply(principal(organizer), past.getPublicId(), rating.getPublicId(),
                new RatingReplyRequest("nova resposta")))
                .isInstanceOf(ForbiddenActionException.class);
        assertThat(rating.getReplyText()).isEqualTo("Trocamos o equipamento.");
    }

    @Test
    void ratingOfABannedUserIsNotDiscountedAgainWhenRemoved() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        Rating rating = new Rating(banned(stranger), past, 1, "spam");
        rating.assignIdForTesting(60);
        when(ratings.findByPublicId(rating.getPublicId())).thenReturn(Optional.of(rating));

        service.removeByModeration(rating.getPublicId());

        // a avaliação de quem está banido já saiu da média quando o banimento foi aplicado
        verify(parties, never()).adjustRatings(anyLong(), anyInt(), anyInt());
        verify(ratings).delete(rating);
    }

    @Test
    void cannotRateBeforeTheEnd() {
        Party future = party(10, organizer, NOW.plus(Duration.ofHours(1)), Duration.ofHours(4));
        when(lookup.requirePublic(partyId)).thenReturn(future);

        assertThatThrownBy(() -> service.upsert(principal(me), partyId, new RatingRequest(5, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("término");
        verify(ratings, never()).save(any());
    }

    @Test
    void cannotRateWithoutAttended() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendanceService.hasAttended(1L, 10L)).thenReturn(false);

        assertThatThrownBy(() -> service.upsert(principal(me), partyId, new RatingRequest(4, "boa")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("foi à festa");
    }

    @Test
    void organizerCannotRateTheirOwnParty() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        when(lookup.requirePublic(partyId)).thenReturn(past);

        assertThatThrownBy(() -> service.upsert(principal(organizer), partyId, new RatingRequest(5, "perfeita")))
                .isInstanceOf(ForbiddenActionException.class)
                .hasMessageContaining("própria festa");
        verify(parties, never()).adjustRatings(anyLong(), anyInt(), anyInt());
    }

    @Test
    void cannotRateAfterTheWindow() {
        Party old = party(10, organizer, NOW.minus(Duration.ofDays(61)), Duration.ofHours(4));
        when(lookup.requirePublic(partyId)).thenReturn(old);

        assertThatThrownBy(() -> service.upsert(principal(me), partyId, new RatingRequest(5, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("60 dias");
        verify(ratings, never()).save(any());
    }

    @Test
    void firstRatingAddsScoreAndCount() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendanceService.hasAttended(1L, 10L)).thenReturn(true);
        when(ratings.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());
        when(ratings.save(any())).thenAnswer(inv -> {
            Rating r = inv.getArgument(0);
            r.assignIdForTesting(99);
            return r;
        });
        when(mapper.toResponse(any())).thenReturn(mock(RatingResponse.class));

        var result = service.upsert(principal(me), partyId, new RatingRequest(4, "  "));

        assertThat(result.created()).isTrue();
        verify(parties).adjustRatings(10L, 4, 1);
        verify(events).publishEvent(new DomainEvent.PartyRated(1L, 10L, 99L));
    }

    @Test
    void editingAdjustsOnlyTheDelta() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        Rating existing = new Rating(me, past, 2, null);
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendanceService.hasAttended(1L, 10L)).thenReturn(true);
        when(ratings.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.of(existing));
        when(mapper.toResponse(any())).thenReturn(mock(RatingResponse.class));

        var result = service.upsert(principal(me), partyId, new RatingRequest(5, "melhorou"));

        assertThat(result.created()).isFalse();
        assertThat(existing.getScore()).isEqualTo(5);
        verify(parties).adjustRatings(10L, 3, 0);
    }

    @Test
    void cancelledPartyCannotBeRated() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        past.cancel(null);
        when(lookup.requirePublic(partyId)).thenReturn(past);

        assertThatThrownBy(() -> service.upsert(principal(me), partyId, new RatingRequest(3, null)))
                .isInstanceOf(BusinessRuleException.class);
        verify(parties, never()).adjustRatings(anyLong(), anyInt(), anyInt());
    }

    @Test
    void organizerRepliesToARatingOfTheirParty() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        Rating rating = new Rating(me, past, 2, "som ruim");
        when(ratings.findByPublicId(rating.getPublicId())).thenReturn(Optional.of(rating));
        when(mapper.toResponse(any())).thenReturn(mock(RatingResponse.class));

        service.reply(principal(organizer), past.getPublicId(), rating.getPublicId(),
                new RatingReplyRequest("  Trocamos o equipamento.  "));

        assertThat(rating.getReplyText()).isEqualTo("Trocamos o equipamento.");
        assertThat(rating.getRepliedAt()).isEqualTo(NOW);
        verify(events).publishEvent(new DomainEvent.RatingReplied(2L, 10L, 1L));
    }

    @Test
    void onlyTheOrganizerOrAdminReplies() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        Rating rating = new Rating(me, past, 2, "som ruim");
        when(ratings.findByPublicId(rating.getPublicId())).thenReturn(Optional.of(rating));

        assertThatThrownBy(() -> service.reply(principal(stranger), past.getPublicId(), rating.getPublicId(),
                new RatingReplyRequest("não é verdade")))
                .isInstanceOf(ForbiddenActionException.class);
        assertThat(rating.getReplyText()).isNull();
    }

    @Test
    void replyToARatingOfAnotherPartyIsNotFound() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        Rating rating = new Rating(me, past, 2, null);
        when(ratings.findByPublicId(rating.getPublicId())).thenReturn(Optional.of(rating));

        assertThatThrownBy(() -> service.reply(principal(organizer), UUID.randomUUID(), rating.getPublicId(),
                new RatingReplyRequest("oi")))
                .isInstanceOf(NotFoundException.class);
    }
}
