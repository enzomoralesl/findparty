package com.findparty.api.service.party;

import java.time.Duration;
import java.util.Optional;

import com.findparty.api.exception.ApiException;
import com.findparty.api.exception.GoneException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.party.PartyRepository;
import com.findparty.api.security.OrganizerPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PartyLookupTest {

    @Mock PartyRepository parties;

    PartyLookup lookup;
    User owner = user(1, "owner", Role.ORGANIZER);
    User admin = user(2, "admin", Role.ADMIN);
    User other = user(3, "other", Role.USER);
    Party party;

    @BeforeEach
    void setUp() {
        lookup = new PartyLookup(parties, new OrganizerPolicy());
        party = party(10, owner, NOW.plus(Duration.ofDays(1)), Duration.ofHours(4));
        lenient().when(parties.findByPublicId(party.getPublicId())).thenReturn(Optional.of(party));
    }

    private void assertHiddenFromThePublic(Class<? extends ApiException> error) {
        assertThatThrownBy(() -> lookup.requirePublic(party.getPublicId())).isInstanceOf(error);
        assertThatThrownBy(() -> lookup.requireVisible(party.getPublicId(), null)).isInstanceOf(error);
        assertThatThrownBy(() -> lookup.requireVisible(party.getPublicId(), other)).isInstanceOf(error);
        assertThat(lookup.requireVisible(party.getPublicId(), owner)).isSameAs(party);
        assertThat(lookup.requireVisible(party.getPublicId(), admin)).isSameAs(party);
    }

    @Test
    void publishedPartyIsVisibleToEveryone() {
        assertThat(lookup.requirePublic(party.getPublicId())).isSameAs(party);
        assertThat(lookup.requireVisible(party.getPublicId(), null)).isSameAs(party);
    }

    @Test
    void cancelledPostponedSuspendedAndEndedPartiesStayVisibleWithTheirStatus() {
        party.postpone("chuva");
        assertThat(lookup.requirePublic(party.getPublicId())).isSameAs(party);
        party.suspend("Organizador suspenso");
        assertThat(lookup.requireVisible(party.getPublicId(), null)).isSameAs(party);
        party.cancel("chuva");
        assertThat(lookup.requirePublic(party.getPublicId())).isSameAs(party);
        party.markEnded();
        assertThat(lookup.requireVisible(party.getPublicId(), null)).isSameAs(party);
    }

    @Test
    void partyRemovedByModerationIsGoneForThePublicWithoutTheReason() {
        party.removeByModeration("evento falso");

        assertHiddenFromThePublic(GoneException.class);
        assertThatThrownBy(() -> lookup.requireVisible(party.getPublicId(), other))
                .satisfies(e -> {
                    assertThat(((ApiException) e).getCode()).isEqualTo("party-removed");
                    assertThat(e.getMessage()).doesNotContain("evento falso");
                });
    }

    @Test
    void draftDoesNotExistForThePublic() {
        Party draft = Party.manual(owner);
        draft.assignIdForTesting(11);
        when(parties.findByPublicId(draft.getPublicId())).thenReturn(Optional.of(draft));
        party = draft;

        assertHiddenFromThePublic(NotFoundException.class);
        // requireAny não aplica visibilidade: é o service que confere a permissão em seguida
        assertThat(lookup.requireAny(draft.getPublicId())).isSameAs(draft);
    }
}
