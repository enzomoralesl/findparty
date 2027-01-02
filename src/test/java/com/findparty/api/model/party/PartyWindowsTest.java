package com.findparty.api.model.party;

import java.time.Duration;

import com.findparty.api.model.user.Role;
import org.junit.jupiter.api.Test;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

/** O que o estado e a data da festa permitem: "vou" antes do fim, "fui" e avaliação dentro do prazo. */
class PartyWindowsTest {

    static final Duration WINDOW = Duration.ofDays(30);

    private static Party startingIn(Duration offset) {
        return party(1, user(1, "org", Role.ORGANIZER), NOW.plus(offset), Duration.ofHours(5));
    }

    @Test
    void publishedPartyAcceptsGoingOnlyUntilItEnds() {
        assertThat(startingIn(Duration.ofHours(-1)).acceptsGoing(NOW)).isTrue();
        assertThat(startingIn(Duration.ofHours(-6)).acceptsGoing(NOW)).isFalse();
    }

    @Test
    void postponedPartyAcceptsGoingEvenAfterItsOriginalDate() {
        Party party = startingIn(Duration.ofDays(-3));
        party.postpone("chuva");

        assertThat(party.acceptsGoing(NOW)).isTrue();
        assertThat(party.isWithinWindowAfterEnd(NOW, WINDOW)).isFalse();
    }

    @Test
    void windowOpensAtTheEndAndCloses() {
        assertThat(startingIn(Duration.ofHours(-1)).isWithinWindowAfterEnd(NOW, WINDOW)).isFalse();
        assertThat(startingIn(Duration.ofDays(-2)).isWithinWindowAfterEnd(NOW, WINDOW)).isTrue();
        assertThat(startingIn(Duration.ofDays(-31)).isWithinWindowAfterEnd(NOW, WINDOW)).isFalse();
    }
}
