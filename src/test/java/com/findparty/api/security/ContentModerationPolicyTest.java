package com.findparty.api.security;

import java.time.Duration;
import java.util.List;

import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import org.junit.jupiter.api.Test;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.moderation;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

class ContentModerationPolicyTest {

    private final ContentModerationPolicy policy = moderation();
    private final User organizer = user(1, "org", Role.ORGANIZER);
    private final User author = user(2, "author", Role.USER);
    private final User stranger = user(3, "x", Role.USER);
    private final User admin = user(4, "admin", Role.ADMIN);
    private final Party party = party(10, organizer, NOW.minus(Duration.ofDays(1)), Duration.ofHours(4));

    @Test
    void commentIsRemovedByAuthorPartyModeratorOrAdmin() {
        Comment c = Comment.onParty(author, party, null, "oi");
        assertThat(policy.canDeleteComment(author, c)).isTrue();
        assertThat(policy.canDeleteComment(organizer, c)).isTrue();
        assertThat(policy.canDeleteComment(admin, c)).isTrue();
        assertThat(policy.canDeleteComment(stranger, c)).isFalse();
    }

    @Test
    void organizerModeratesCommentsOnPostsOfTheirParty() {
        Post post = new Post(author, party, "foto da festa", List.of());
        Comment c = Comment.onPost(stranger, post, null, "spam");
        assertThat(policy.canDeleteComment(organizer, c)).isTrue();
        assertThat(policy.canDeletePost(organizer, post)).isTrue();
    }

    @Test
    void demotedOrganizerNoLongerModeratesButAuthorsKeepTheirRights() {
        Comment c = Comment.onParty(author, party, null, "oi");
        Post post = new Post(author, party, "foto", List.of());
        organizer.setRole(Role.USER);

        assertThat(policy.canDeleteComment(organizer, c)).isFalse();
        assertThat(policy.canDeletePost(organizer, post)).isFalse();
        assertThat(policy.canDeleteComment(author, c)).isTrue();
    }
}
