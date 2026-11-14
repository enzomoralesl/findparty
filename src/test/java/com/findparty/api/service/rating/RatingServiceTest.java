package com.findparty.api.service.rating;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.dto.request.rating.RatingRequest;
import com.findparty.api.dto.response.rating.RatingResponse;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.mapper.RatingMapper;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.rating.Rating;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.interaction.AttendanceService;
import com.findparty.api.service.party.PartyLookup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RatingServiceTest {

    @Mock RatingRepository ratings;
    @Mock PartyRepository parties;
    @Mock UserRepository users;
    @Mock PartyLookup lookup;
    @Mock AttendanceService attendanceService;
    @Mock RatingMapper mapper;
    @Mock ApplicationEventPublisher events;

    RatingService service;
    User me;
    UUID partyId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new RatingService(ratings, parties, users, lookup, attendanceService, mapper, events, fixedClock());
        me = user(1, "me", Role.USER);
    }

    @Test
    void cannotRateBeforeTheEnd() {
        Party future = party(10, user(2, "org", Role.ORGANIZER), NOW.plus(Duration.ofHours(1)), Duration.ofHours(4));
        when(lookup.requirePublic(partyId)).thenReturn(future);

        assertThatThrownBy(() -> service.upsert(me, partyId, new RatingRequest(5, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("término");
        verify(ratings, never()).save(any());
    }

    @Test
    void cannotRateWithoutAttended() {
        Party past = party(10, user(2, "org", Role.ORGANIZER), NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendanceService.hasAttended(1L, 10L)).thenReturn(false);

        assertThatThrownBy(() -> service.upsert(me, partyId, new RatingRequest(4, "boa")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("foi à festa");
    }

    @Test
    void firstRatingAddsScoreAndCount() {
        Party past = party(10, user(2, "org", Role.ORGANIZER), NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendanceService.hasAttended(1L, 10L)).thenReturn(true);
        when(ratings.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());
        when(users.getReferenceById(1L)).thenReturn(me);
        when(ratings.save(any())).thenAnswer(inv -> {
            Rating r = inv.getArgument(0);
            r.assignIdForTesting(99);
            return r;
        });
        when(mapper.toResponse(any())).thenReturn(mock(RatingResponse.class));

        var result = service.upsert(me, partyId, new RatingRequest(4, "  "));

        assertThat(result.created()).isTrue();
        verify(parties).adjustRatings(10L, 4, 1);
    }

    @Test
    void editingAdjustsOnlyTheDelta() {
        Party past = party(10, user(2, "org", Role.ORGANIZER), NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        Rating existing = new Rating(me, past, 2, null);
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendanceService.hasAttended(1L, 10L)).thenReturn(true);
        when(ratings.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.of(existing));
        when(mapper.toResponse(any())).thenReturn(mock(RatingResponse.class));

        var result = service.upsert(me, partyId, new RatingRequest(5, "melhorou"));

        assertThat(result.created()).isFalse();
        assertThat(existing.getScore()).isEqualTo(5);
        verify(parties).adjustRatings(10L, 3, 0);
    }

    @Test
    void cancelledPartyCannotBeRated() {
        Party past = party(10, user(2, "org", Role.ORGANIZER), NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        past.cancel(null);
        when(lookup.requirePublic(partyId)).thenReturn(past);

        assertThatThrownBy(() -> service.upsert(me, partyId, new RatingRequest(3, null)))
                .isInstanceOf(BusinessRuleException.class);
        verify(parties, never()).adjustRatings(anyLong(), anyInt(), anyInt());
    }
}
