package com.findparty.api.service.interaction;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.mapper.PartyMapper;
import com.findparty.api.model.interaction.Attendance;
import com.findparty.api.model.interaction.AttendanceStatus;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.interaction.AttendanceRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.follow.FollowService;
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
import static com.findparty.api.support.TestFixtures.props;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttendanceServiceTest {

    @Mock AttendanceRepository attendances;
    @Mock PartyRepository parties;
    @Mock RatingRepository ratings;
    @Mock UserRepository users;
    @Mock PartyLookup lookup;
    @Mock PartyMapper partyMapper;
    @Mock FollowService followService;
    @Mock ApplicationEventPublisher events;

    AttendanceService service;
    User me;
    User organizer;
    UUID partyId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AttendanceService(attendances, parties, ratings, users, lookup, partyMapper, followService,
                events, props(), fixedClock());
        me = user(1, "me", Role.USER);
        organizer = user(2, "org", Role.ORGANIZER);
    }

    @Test
    void goingBeforeTheEndIsAllowedAndIncrementsCounter() {
        Party future = party(10, organizer, NOW.plus(Duration.ofDays(1)), Duration.ofHours(5));
        when(lookup.requirePublic(partyId)).thenReturn(future);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());
        when(users.getReferenceById(1L)).thenReturn(me);
        when(attendances.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response = service.set(me, partyId, AttendanceStatus.GOING);

        assertThat(response.status()).isEqualTo(AttendanceStatus.GOING);
        verify(parties).incrementGoing(10L, 1);
    }

    @Test
    void goingAfterTheEndIsRejected() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(2)), Duration.ofHours(5));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.set(me, partyId, AttendanceStatus.GOING))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void attendedBeforeTheEndIsRejected() {
        Party ongoing = party(10, organizer, NOW.minus(Duration.ofHours(1)), Duration.ofHours(5));
        when(lookup.requirePublic(partyId)).thenReturn(ongoing);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.set(me, partyId, AttendanceStatus.ATTENDED))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("depois do término");
    }

    @Test
    void attendedAfterTheWindowIsRejected() {
        Party old = party(10, organizer, NOW.minus(Duration.ofDays(40)), Duration.ofHours(5));
        when(lookup.requirePublic(partyId)).thenReturn(old);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.set(me, partyId, AttendanceStatus.ATTENDED))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void attendedWithoutPreviousGoingIsAllowed() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(5));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());
        when(users.getReferenceById(1L)).thenReturn(me);
        when(attendances.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response = service.set(me, partyId, AttendanceStatus.ATTENDED);

        assertThat(response.status()).isEqualTo(AttendanceStatus.ATTENDED);
        verify(parties, never()).incrementGoing(anyLong(), anyInt());
    }

    @Test
    void goingBecomesAttendedAndDecrementsGoingCounter() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(5));
        Attendance going = Attendance.going(me, past, NOW.minus(Duration.ofDays(3)));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.of(going));

        var response = service.set(me, partyId, AttendanceStatus.ATTENDED);

        assertThat(response.status()).isEqualTo(AttendanceStatus.ATTENDED);
        verify(parties).incrementGoing(10L, -1);
    }

    @Test
    void cannotRemoveAttendedWhenRatingExists() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(5));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.of(Attendance.attended(me, past, NOW)));
        when(ratings.existsByUserIdAndPartyId(1L, 10L)).thenReturn(true);

        assertThatThrownBy(() -> service.remove(me, partyId)).isInstanceOf(ConflictException.class);
    }

    @Test
    void attendedOnCancelledPartyIsRejected() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(5));
        past.cancel("chuva");
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.set(me, partyId, AttendanceStatus.ATTENDED))
                .isInstanceOf(BusinessRuleException.class);
    }
}
