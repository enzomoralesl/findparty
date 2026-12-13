package com.findparty.api.service.interaction;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.mapper.PartyMapper;
import com.findparty.api.model.interaction.Attendance;
import com.findparty.api.model.interaction.AttendanceStatus;
import com.findparty.api.model.party.AgeRating;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.interaction.AttendanceRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.OrganizerPolicy;
import com.findparty.api.service.follow.FollowService;
import com.findparty.api.service.party.PartyLookup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.currentUser;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.principal;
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
    @Mock PartyLookup lookup;
    @Mock PartyMapper partyMapper;
    @Mock FollowService followService;
    @Mock ApplicationEventPublisher events;

    AttendanceService service;
    User me;
    AuthenticatedUser principal;
    User organizer;
    UUID partyId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        me = user(1, "me", Role.USER);
        principal = principal(me);
        organizer = user(2, "org", Role.ORGANIZER);
        service = new AttendanceService(attendances, parties, ratings, lookup, new OrganizerPolicy(),
                currentUser(me), partyMapper, followService, events, props(), fixedClock());
    }

    @Test
    void goingBeforeTheEndIsAllowedAndIncrementsCounter() {
        Party future = party(10, organizer, NOW.plus(Duration.ofDays(1)), Duration.ofHours(5));
        when(lookup.requirePublic(partyId)).thenReturn(future);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());
        when(attendances.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response = service.set(principal, partyId, AttendanceStatus.GOING);

        assertThat(response.status()).isEqualTo(AttendanceStatus.GOING);
        verify(parties).incrementGoing(10L, 1);
    }

    @Test
    void goingAfterTheEndIsRejected() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(2)), Duration.ofHours(5));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.set(principal, partyId, AttendanceStatus.GOING))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void goingOnPostponedPartyIsAllowed() {
        Party postponed = party(10, organizer, NOW.plus(Duration.ofDays(1)), Duration.ofHours(5));
        postponed.postpone("chuva");
        when(lookup.requirePublic(partyId)).thenReturn(postponed);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());
        when(attendances.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response = service.set(principal, partyId, AttendanceStatus.GOING);

        assertThat(response.status()).isEqualTo(AttendanceStatus.GOING);
    }

    /**
     * Salvaguarda da classificação etária. Com a idade mínima de cadastro padrão (18) ninguém abaixo dela tem
     * conta e a regra nunca dispara; ela passa a valer com {@code app.signup.min-age} abaixo de 18, como aqui.
     */
    @Test
    void underageUserCannotMarkGoingOnAdultPartyWhenSignupAllowsMinors() {
        service = new AttendanceService(attendances, parties, ratings, lookup, new OrganizerPolicy(),
                currentUser(me), partyMapper, followService, events, props(16), fixedClock());
        Party future = party(10, organizer, NOW.plus(Duration.ofDays(1)), Duration.ofHours(5));
        future.setAgeRating(AgeRating.DEZOITO);
        me.setBirthDate(LocalDate.of(2010, 1, 1)); // 16 anos na data da festa: conta válida com min-age 16
        when(lookup.requirePublic(partyId)).thenReturn(future);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.set(principal, partyId, AttendanceStatus.GOING))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("maiores de 18");
        verify(parties, never()).incrementGoing(anyLong(), anyInt());
    }

    @Test
    void unknownBirthDateDoesNotBlockGoing() {
        Party future = party(10, organizer, NOW.plus(Duration.ofDays(1)), Duration.ofHours(5));
        future.setAgeRating(AgeRating.DEZOITO);
        when(lookup.requirePublic(partyId)).thenReturn(future);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());
        when(attendances.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.set(principal, partyId, AttendanceStatus.GOING).status()).isEqualTo(AttendanceStatus.GOING);
    }

    @Test
    void attendedBeforeTheEndIsRejected() {
        Party ongoing = party(10, organizer, NOW.minus(Duration.ofHours(1)), Duration.ofHours(5));
        when(lookup.requirePublic(partyId)).thenReturn(ongoing);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.set(principal, partyId, AttendanceStatus.ATTENDED))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("depois do término");
    }

    @Test
    void attendedAfterTheWindowIsRejected() {
        Party old = party(10, organizer, NOW.minus(Duration.ofDays(40)), Duration.ofHours(5));
        when(lookup.requirePublic(partyId)).thenReturn(old);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.set(principal, partyId, AttendanceStatus.ATTENDED))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void establishedAccountMarksAttendedWithoutPreviousGoing() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(5));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());
        when(attendances.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response = service.set(principal, partyId, AttendanceStatus.ATTENDED);

        assertThat(response.status()).isEqualTo(AttendanceStatus.ATTENDED);
        verify(parties, never()).incrementGoing(anyLong(), anyInt());
    }

    @Test
    void newAccountCannotMarkAttendedWithoutPreviousGoing() {
        me.assignCreatedAtForTesting(NOW.minus(Duration.ofHours(2)));
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(5));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.set(principal, partyId, AttendanceStatus.ATTENDED))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Contas novas");
        verify(attendances, never()).save(any());
    }

    @Test
    void newAccountThatSaidGoingBeforeTheStartCanMarkAttended() {
        me.assignCreatedAtForTesting(NOW.minus(Duration.ofDays(2)));
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(5));
        Attendance going = Attendance.going(me, past, past.getStartsAt().minus(Duration.ofHours(3)));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.of(going));

        var response = service.set(principal, partyId, AttendanceStatus.ATTENDED);

        assertThat(response.status()).isEqualTo(AttendanceStatus.ATTENDED);
        verify(parties).incrementGoing(10L, -1);
    }

    @Test
    void newAccountThatSaidGoingAfterTheStartCannotMarkAttended() {
        me.assignCreatedAtForTesting(NOW.minus(Duration.ofDays(1)));
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(5));
        Attendance going = Attendance.going(me, past, past.getStartsAt().plus(Duration.ofHours(1)));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.of(going));

        assertThatThrownBy(() -> service.set(principal, partyId, AttendanceStatus.ATTENDED))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(going.getStatus()).isEqualTo(AttendanceStatus.GOING);
        verify(parties, never()).incrementGoing(anyLong(), anyInt());
    }

    @Test
    void cannotRemoveAttendedWhenRatingExists() {
        Party past = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(5));
        when(lookup.requirePublic(partyId)).thenReturn(past);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.of(Attendance.attended(me, past, NOW)));
        when(ratings.existsByUserIdAndPartyId(1L, 10L)).thenReturn(true);

        assertThatThrownBy(() -> service.remove(principal, partyId)).isInstanceOf(ConflictException.class);
    }

    @Test
    void attendedOnCancelledOrPostponedPartyIsRejected() {
        Party cancelled = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(5));
        cancelled.cancel("chuva");
        when(lookup.requirePublic(partyId)).thenReturn(cancelled);
        when(attendances.findByUserIdAndPartyId(1L, 10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.set(principal, partyId, AttendanceStatus.ATTENDED))
                .isInstanceOf(BusinessRuleException.class);

        Party postponed = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(5));
        postponed.postpone(null);
        when(lookup.requirePublic(partyId)).thenReturn(postponed);

        assertThatThrownBy(() -> service.set(principal, partyId, AttendanceStatus.ATTENDED))
                .isInstanceOf(BusinessRuleException.class);
    }
}
