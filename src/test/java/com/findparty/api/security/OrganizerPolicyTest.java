package com.findparty.api.security;

import java.time.Duration;

import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.model.venue.Venue;
import org.junit.jupiter.api.Test;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Poderes de organizador: papel ORGANIZER ativo E dono do recurso, ou ADMIN. */
class OrganizerPolicyTest {

    private final OrganizerPolicy policy = new OrganizerPolicy();
    private final User owner = user(1, "owner", Role.ORGANIZER);
    private final User other = user(2, "other", Role.ORGANIZER);
    private final User admin = user(3, "admin", Role.ADMIN);
    private final User regular = user(4, "regular", Role.USER);

    private Party ownedParty() {
        return party(10, owner, NOW.plus(Duration.ofDays(1)), Duration.ofHours(4));
    }

    private Venue ownedVenue() {
        Venue venue = Venue.createdBy(owner);
        venue.assignIdForTesting(20);
        return venue;
    }

    /** Todos os poderes sobre a festa e o local, de uma vez. */
    private void assertAllPowers(User user, boolean expected) {
        Party party = ownedParty();
        assertThat(policy.canManageParty(user, party)).isEqualTo(expected);
        assertThat(policy.canReplyToRatings(user, party)).isEqualTo(expected);
        assertThat(policy.canModerateContent(user, party)).isEqualTo(expected);
        assertThat(policy.seesAllAttendees(user, party)).isEqualTo(expected);
        assertThat(policy.canManageVenue(user, ownedVenue())).isEqualTo(expected);
    }

    @Test
    void ownerWithOrganizerRoleHasEveryPower() {
        assertAllPowers(owner, true);
    }

    @Test
    void adminHasEveryPower() {
        assertAllPowers(admin, true);
    }

    @Test
    void anotherOrganizerOrARegularUserHasNone() {
        assertAllPowers(other, false);
        assertAllPowers(regular, false);
    }

    @Test
    void demotedOwnerLosesEveryPowerAtOnceAndRegainsThemWhenPromotedAgain() {
        owner.setRole(Role.USER);
        assertAllPowers(owner, false);
        assertThatThrownBy(() -> policy.requireCanManageParty(owner, ownedParty()))
                .isInstanceOf(ForbiddenActionException.class)
                .hasMessageContaining("gerida pela administração");
        assertThatThrownBy(() -> policy.requireCanManageVenue(owner, ownedVenue()))
                .isInstanceOf(ForbiddenActionException.class)
                .hasMessageContaining("gerido pela administração");

        owner.setRole(Role.ORGANIZER);
        assertAllPowers(owner, true);
    }

    @Test
    void demotedOwnerStillSeesTheirOwnDraftReadOnly() {
        Party draft = Party.manual(owner);
        draft.assignIdForTesting(12);
        owner.setRole(Role.USER);

        assertThat(policy.canSeeHidden(owner, draft)).isTrue();
        assertThat(policy.canManageParty(owner, draft)).isFalse();
        assertThat(policy.canSeeHidden(other, draft)).isFalse();
    }

    @Test
    void unclaimedImportedPartyIsManagedOnlyByAdmin() {
        Party imported = Party.imported("ticketmaster", "abc");
        imported.assignIdForTesting(11);

        assertThat(policy.canManageParty(admin, imported)).isTrue();
        assertThat(policy.canManageParty(owner, imported)).isFalse();
        assertThatThrownBy(() -> policy.requireCanManageParty(owner, imported)).hasMessageContaining("importadas");

        imported.assignOrganizer(owner);
        assertThat(policy.canManageParty(owner, imported)).isTrue();
    }

    @Test
    void importedVenueIsManagedOnlyByAdmin() {
        Venue imported = Venue.imported("ticketmaster", "v-1");
        assertThat(policy.canManageVenue(admin, imported)).isTrue();
        assertThat(policy.canManageVenue(owner, imported)).isFalse();
    }
}
