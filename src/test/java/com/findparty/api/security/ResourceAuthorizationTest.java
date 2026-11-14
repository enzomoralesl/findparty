package com.findparty.api.security;

import java.time.Duration;

import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.util.GeoUtils;
import org.junit.jupiter.api.Test;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ResourceAuthorizationTest {

    private final ResourceAuthorization authz = new ResourceAuthorization();
    private final User owner = user(1, "owner", Role.ORGANIZER);
    private final User other = user(2, "other", Role.ORGANIZER);
    private final User admin = user(3, "admin", Role.ADMIN);
    private final User regular = user(4, "regular", Role.USER);

    @Test
    void ownerAndAdminCanEditManualParty() {
        Party p = party(10, owner, NOW.plus(Duration.ofDays(1)), Duration.ofHours(4));
        assertThat(authz.canEditParty(owner, p)).isTrue();
        assertThat(authz.canEditParty(admin, p)).isTrue();
        assertThat(authz.canEditParty(other, p)).isFalse();
        assertThatThrownBy(() -> authz.requireCanEditParty(other, p)).isInstanceOf(ForbiddenActionException.class);
    }

    @Test
    void importedPartyOnlyEditableByAdmin() {
        Party imported = Party.imported("ticketmaster", "abc");
        imported.assignIdForTesting(11);
        imported.setLocation(GeoUtils.point(0, 0));
        assertThat(authz.canEditParty(admin, imported)).isTrue();
        assertThat(authz.canEditParty(owner, imported)).isFalse();
        assertThatThrownBy(() -> authz.requireCanEditParty(owner, imported))
                .hasMessageContaining("importadas");
    }

    @Test
    void commentCanBeDeletedByAuthorPartyOrganizerOrAdmin() {
        Party p = party(10, owner, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        Comment c = Comment.onParty(regular, p, null, "oi");
        assertThat(authz.canDeleteComment(regular, c)).isTrue();
        assertThat(authz.canDeleteComment(owner, c)).isTrue();
        assertThat(authz.canDeleteComment(admin, c)).isTrue();
        assertThat(authz.canDeleteComment(other, c)).isFalse();
    }

    @Test
    void organizerModeratesCommentsOnPostsOfHisParty() {
        Party p = party(10, owner, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));
        Post post = new Post(regular, p, "foto da festa", java.util.List.of());
        Comment c = Comment.onPost(other, post, null, "spam");
        assertThat(authz.canDeleteComment(owner, c)).isTrue();
        assertThat(authz.canDeleteComment(regular, c)).isFalse();
    }

    @Test
    void draftVisibleOnlyToOwnerAndAdmin() {
        Party draft = Party.manual(owner);
        draft.assignIdForTesting(12);
        assertThat(authz.canSeeDraft(owner, draft)).isTrue();
        assertThat(authz.canSeeDraft(admin, draft)).isTrue();
        assertThat(authz.canSeeDraft(other, draft)).isFalse();
    }
}
