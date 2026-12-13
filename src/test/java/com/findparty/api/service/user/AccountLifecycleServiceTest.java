package com.findparty.api.service.user;

import java.util.List;

import com.findparty.api.model.party.PartyClaimStatus;
import com.findparty.api.model.user.OrganizerRequestStatus;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.follow.FollowRequestRepository;
import com.findparty.api.repository.notification.NotificationRepository;
import com.findparty.api.repository.party.PartyClaimRepository;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.user.AccountCleanupRepository;
import com.findparty.api.repository.user.OrganizerRequestRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.repository.user.UserTokenRepository;
import com.findparty.api.service.auth.RefreshTokenService;
import com.findparty.api.service.party.OrganizerPartiesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountLifecycleServiceTest {

    @Mock FollowRepository follows;
    @Mock FollowRequestRepository followRequests;
    @Mock UserBlockRepository blocks;
    @Mock UserTokenRepository userTokens;
    @Mock NotificationRepository notifications;
    @Mock RatingRepository ratings;
    @Mock PartyRepository parties;
    @Mock OrganizerRequestRepository organizerRequests;
    @Mock PartyClaimRepository partyClaims;
    @Mock AccountCleanupRepository cleanup;
    @Mock OrganizerPartiesService organizerParties;
    @Mock RefreshTokenService refreshTokens;

    AccountLifecycleService service;
    User user;

    @BeforeEach
    void setUp() {
        service = new AccountLifecycleService(follows, followRequests, blocks, userTokens, notifications, ratings,
                parties, organizerRequests, partyClaims, cleanup, organizerParties, refreshTokens, fixedClock());
        user = user(7, "dj", Role.ORGANIZER);
    }

    // ---------------- banimento ----------------

    @Test
    void banEndsSessionsSuspendsUpcomingPartiesAndRecomputesTheAveragesItRated() {
        when(organizerParties.suspendAllUpcoming(7L, 1L)).thenReturn(2);
        when(ratings.findPartyIdsByUserId(7L)).thenReturn(List.of(10L, 11L));

        int suspended = service.ban(user, 1L);

        assertThat(suspended).isEqualTo(2);
        assertThat(user.isEnabled()).isFalse();
        verify(refreshTokens).revokeAll(7L);
        verify(parties).recomputeRatings(List.of(10L, 11L));
    }

    @Test
    void unbanBringsPartiesAndAveragesBack() {
        user.setEnabled(false);
        when(organizerParties.resumeSuspended(7L, 1L)).thenReturn(2);
        when(ratings.findPartyIdsByUserId(7L)).thenReturn(List.of(10L));

        int resumed = service.unban(user, 1L);

        assertThat(resumed).isEqualTo(2);
        assertThat(user.isEnabled()).isTrue();
        verify(parties).recomputeRatings(List.of(10L));
        verify(refreshTokens, never()).revokeAll(anyLong());
    }

    @Test
    void userWithoutRatingsDoesNotTriggerARecompute() {
        when(ratings.findPartyIdsByUserId(7L)).thenReturn(List.of());

        service.ban(user, 1L);

        verify(parties, never()).recomputeRatings(any());
    }

    // ---------------- exclusão ----------------

    @Test
    void deleteCancelsPendingRequestsAndUpcomingPartiesBeforeCleaningEverythingUp() {
        when(organizerParties.cancelAllOpen(7L, "Conta do organizador excluída", 7L)).thenReturn(3);
        when(ratings.findPartyIdsByUserId(7L)).thenReturn(List.of(10L));

        int cancelled = service.delete(user, 7L);

        assertThat(cancelled).isEqualTo(3);
        verify(organizerRequests).closePendingOf(7L, OrganizerRequestStatus.PENDING, OrganizerRequestStatus.CANCELLED, NOW);
        verify(partyClaims).closePendingOf(7L, PartyClaimStatus.PENDING, PartyClaimStatus.CANCELLED, NOW);
        verify(organizerParties).deleteDrafts(7L);
        verify(cleanup).removeLikes(7L);
        verify(cleanup).removeFavorites(7L);
        verify(cleanup).removeGoing(7L);
        verify(cleanup).removeVenueFollows(7L);
        verify(cleanup).removeActivities(7L);
        verify(cleanup).removeMentionsOf(7L);
        verify(follows).deleteAllInvolving(7L);
        verify(followRequests).deleteAllInvolving(7L);
        verify(blocks).deleteAllInvolving(7L);
        verify(userTokens).deleteAllForUser(7L);
        verify(notifications).deleteAllForRecipient(7L);
        verify(refreshTokens).revokeAll(7L);
    }

    @Test
    void becomingOrganizerOrAdminUndoesTheBlocksBecauseOnlyRegularUsersBlock() {
        User regular = user(8, "fa", Role.USER);

        service.changeRole(regular, Role.ORGANIZER);

        assertThat(regular.getRole()).isEqualTo(Role.ORGANIZER);
        verify(blocks).deleteAllInvolving(8L);
    }

    @Test
    void goingBackToRegularUserKeepsNothingToUndo() {
        service.changeRole(user, Role.USER);

        assertThat(user.getRole()).isEqualTo(Role.USER);
        verify(blocks, never()).deleteAllInvolving(anyLong());
    }

    @Test
    void ratingsAreRemovedBeforeTheAveragesAreRecomputed() {
        when(ratings.findPartyIdsByUserId(7L)).thenReturn(List.of(10L, 12L));

        service.delete(user, 7L);

        InOrder order = inOrder(ratings, parties);
        order.verify(ratings).deleteAllByUserId(7L);
        order.verify(parties).recomputeRatings(List.of(10L, 12L));
    }

    @Test
    void personalDataIsAnonymizedAndCommentsArePreservedUnderTheDeletedName() {
        when(ratings.findPartyIdsByUserId(7L)).thenReturn(List.of());
        user.setPrivateAccount(true);

        service.delete(user, 7L);

        assertThat(user.isDeleted()).isTrue();
        assertThat(user.getName()).isEqualTo(User.DELETED_NAME);
        assertThat(user.getUsername()).isEqualTo("deleted_7");
        assertThat(user.getEmail()).isEqualTo("deleted_7@deleted.invalid");
        assertThat(user.getBirthDate()).isNull();
        assertThat(user.isPrivateAccount()).isFalse();
    }
}
