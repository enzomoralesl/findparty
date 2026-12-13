package com.findparty.api.mapper;

import java.time.Duration;
import java.time.Instant;

import com.findparty.api.model.notification.Notification;
import com.findparty.api.model.notification.NotificationType;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.service.media.MediaService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.banned;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

class NotificationMapperTest {

    private final NotificationMapper mapper = new NotificationMapper(new UserMapper(Mockito.mock(MediaService.class)));
    private final User fan = user(1, "fan", Role.USER);
    private final User organizer = user(2, "org", Role.ORGANIZER);
    private final Party party = party(10, organizer, NOW.plus(Duration.ofDays(2)), Duration.ofHours(5));

    private static Notification snapshot(Notification n, String title, Instant startsAt) {
        ReflectionTestUtils.setField(n, "snapshotTitle", title);
        ReflectionTestUtils.setField(n, "snapshotStartsAt", startsAt);
        return n;
    }

    @Test
    void removedPartyNoticeForTheAudienceCarriesTheSnapshotAndNoLink() {
        Notification n = snapshot(new Notification(fan, NotificationType.PARTY_REMOVED, null, null, null, NOW),
                "Rave antiga", NOW.plus(Duration.ofDays(2)));

        var response = mapper.toResponse(n);

        assertThat(response.partyId()).isNull();
        assertThat(response.partyTitle()).isEqualTo("Rave antiga");
        assertThat(response.partyStartsAt()).isEqualTo(NOW.plus(Duration.ofDays(2)));
    }

    @Test
    void organizerKeepsTheLinkToTheirRemovedParty() {
        party.removeByModeration("golpe");
        Notification n = new Notification(organizer, NotificationType.PARTY_REMOVED, null, party, null, NOW);

        assertThat(mapper.toResponse(n).partyId()).isEqualTo(party.getPublicId());
    }

    @Test
    void olderNoticesStopLinkingToAPartyThatWasRemovedAfterwards() {
        Notification reminder = new Notification(fan, NotificationType.PARTY_REMINDER, null, party, null, NOW);
        party.removeByModeration("golpe");

        var response = mapper.toResponse(reminder);

        assertThat(response.partyId()).isNull();
        assertThat(response.partyTitle()).isEqualTo(party.getTitle());
    }

    @Test
    void actorThatBlockedTheRecipientIsNotShown() {
        User actor = user(3, "actor", Role.ORGANIZER);
        Notification n = new Notification(fan, NotificationType.PARTY_CANCELLED, actor, party, null, NOW);

        assertThat(mapper.toResponse(n, true).actor()).isNull();
        assertThat(mapper.toResponse(n, false).actor()).isNotNull();
    }

    @Test
    void actorThatWasBannedLaterIsNotShown() {
        User actor = user(3, "actor", Role.USER);
        Notification n = new Notification(fan, NotificationType.NEW_FOLLOWER, actor, null, null, NOW);
        banned(actor);

        assertThat(mapper.toResponse(n).actor()).isNull();
    }
}
