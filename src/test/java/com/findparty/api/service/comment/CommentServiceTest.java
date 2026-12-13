package com.findparty.api.service.comment;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.findparty.api.dto.request.comment.CommentRequest;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.CommentMapper;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.comment.CommentRepository;
import com.findparty.api.repository.post.PostRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.mention.MentionService;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.service.post.PostService;
import com.findparty.api.service.user.EmailVerificationPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.banned;
import static com.findparty.api.support.TestFixtures.blockPolicy;
import static com.findparty.api.support.TestFixtures.moderation;
import static com.findparty.api.support.TestFixtures.currentUser;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.principal;
import static com.findparty.api.support.TestFixtures.user;
import static com.findparty.api.support.TestFixtures.visibility;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CommentServiceTest {

    @Mock CommentRepository comments;
    @Mock PostRepository posts;
    @Mock UserBlockRepository blocks;
    @Mock FollowRepository follows;
    @Mock PartyLookup lookup;
    @Mock PostService postService;
    @Mock EmailVerificationPolicy emailPolicy;
    @Mock AuditService audit;
    @Mock CommentMapper mapper;
    @Mock ApplicationEventPublisher events;
    @Mock MentionService mentions;

    CommentService service;
    User me;
    User organizer;
    User stranger;
    Party party;
    UUID partyId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        me = user(1, "me", Role.USER);
        organizer = user(2, "org", Role.ORGANIZER);
        stranger = user(3, "x", Role.USER);
        party = party(10, organizer, NOW.plus(Duration.ofDays(1)), Duration.ofHours(4));
        service = new CommentService(comments, posts, lookup, postService, blockPolicy(blocks), moderation(),
                visibility(blocks, follows), currentUser(me, organizer, stranger), emailPolicy, audit, mapper,
                mentions, events, fixedClock());
    }

    @Test
    void userBlockedByTheAuthorOfTheParentCannotReply() {
        Comment top = Comment.onParty(stranger, party, null, "topo");
        top.assignIdForTesting(100);
        when(lookup.requirePublic(partyId)).thenReturn(party);
        when(comments.findByPublicId(top.getPublicId())).thenReturn(Optional.of(top));
        lenient().when(blocks.existsByBlockerIdAndBlockedId(3L, 1L)).thenReturn(true);

        assertThatThrownBy(() -> service.commentOnParty(principal(me), partyId,
                new CommentRequest("oi", top.getPublicId())))
                .isInstanceOf(ForbiddenActionException.class);
        verify(comments, never()).save(any());
    }

    @Test
    void demotedOrganizerCannotRemoveCommentsOfTheirParty() {
        Comment c = Comment.onParty(me, party, null, "texto");
        c.assignIdForTesting(100);
        when(comments.findByPublicId(c.getPublicId())).thenReturn(Optional.of(c));
        organizer.setRole(Role.USER);

        assertThatThrownBy(() -> service.delete(principal(organizer), c.getPublicId()))
                .isInstanceOf(ForbiddenActionException.class);
        assertThat(c.isDeleted()).isFalse();
    }

    @Test
    void commentOfABannedAuthorIsNotFoundForOthers() {
        Comment c = Comment.onParty(banned(stranger), party, null, "texto");
        when(comments.findByPublicId(c.getPublicId())).thenReturn(Optional.of(c));

        assertThatThrownBy(() -> service.replies(c.getPublicId(), principal(me), PageRequest.of(0, 20)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void listingMarksCommentsOfBlockedAuthorsInsteadOfDroppingThem() {
        Comment fromBlocked = Comment.onParty(stranger, party, null, "texto");
        fromBlocked.assignIdForTesting(200);
        Comment fromOther = Comment.onParty(organizer, party, null, "outro");
        fromOther.assignIdForTesting(201);
        when(lookup.requirePublic(partyId)).thenReturn(party);
        when(comments.findTopLevelByParty(eq(10L), eq(false), eq(1L), any()))
                .thenReturn(new PageImpl<>(List.of(fromBlocked, fromOther)));
        when(blocks.findBlockedIds(1L)).thenReturn(Set.of(3L));

        service.listForParty(partyId, principal(me), PageRequest.of(0, 20));

        verify(mapper).toResponse(fromBlocked, List.of(), true, List.of());
        verify(mapper).toResponse(fromOther, List.of(), false, List.of());
    }

    @Test
    void cannotReplyToAReply() {
        Comment top = Comment.onParty(organizer, party, null, "topo");
        top.assignIdForTesting(100);
        Comment reply = Comment.onParty(organizer, party, top, "resposta");
        reply.assignIdForTesting(101);
        UUID replyId = reply.getPublicId();
        when(lookup.requirePublic(partyId)).thenReturn(party);
        when(comments.findByPublicId(replyId)).thenReturn(Optional.of(reply));

        assertThatThrownBy(() -> service.commentOnParty(principal(me), partyId, new CommentRequest("oi", replyId)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("1 nível");
        verify(comments, never()).save(any());
    }

    @Test
    void parentMustBelongToSameParty() {
        Party otherParty = party(11, organizer, NOW.plus(Duration.ofDays(2)), Duration.ofHours(4));
        Comment top = Comment.onParty(organizer, otherParty, null, "outra festa");
        top.assignIdForTesting(100);
        when(lookup.requirePublic(partyId)).thenReturn(party);
        when(comments.findByPublicId(top.getPublicId())).thenReturn(Optional.of(top));

        assertThatThrownBy(() -> service.commentOnParty(principal(me), partyId,
                new CommentRequest("oi", top.getPublicId())))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void userBlockedByTheOrganizerCannotCommentOnTheParty() {
        when(lookup.requirePublic(partyId)).thenReturn(party);
        when(blocks.existsByBlockerIdAndBlockedId(2L, 1L)).thenReturn(true);

        assertThatThrownBy(() -> service.commentOnParty(principal(me), partyId, new CommentRequest("oi", null)))
                .isInstanceOf(ForbiddenActionException.class);
        verify(comments, never()).save(any());
    }

    @Test
    void strangerCannotDeleteComment() {
        Comment c = Comment.onParty(organizer, party, null, "texto");
        c.assignIdForTesting(100);
        when(comments.findByPublicId(c.getPublicId())).thenReturn(Optional.of(c));

        assertThatThrownBy(() -> service.delete(principal(stranger), c.getPublicId()))
                .isInstanceOf(ForbiddenActionException.class);
        assertThat(c.isDeleted()).isFalse();
    }

    @Test
    void organizerDeletesAsModeratorAndTheActionIsAudited() {
        Comment c = Comment.onParty(me, party, null, "texto");
        c.assignIdForTesting(100);
        when(comments.findByPublicId(c.getPublicId())).thenReturn(Optional.of(c));

        service.delete(principal(organizer), c.getPublicId());

        assertThat(c.isDeleted()).isTrue();
        assertThat(c.isDeletedByModerator()).isTrue();
        verify(audit).record(organizer, ModerationActionType.COMMENT_REMOVED, "COMMENT", c.getPublicId(), null);
        verify(events).publishEvent(new DomainEvent.CommentRemoved(1L, 10L, 100L));
    }

    @Test
    void authorDeletingTheirOwnCommentIsNotAudited() {
        Comment c = Comment.onParty(me, party, null, "texto");
        c.assignIdForTesting(100);
        when(comments.findByPublicId(c.getPublicId())).thenReturn(Optional.of(c));

        service.delete(principal(me), c.getPublicId());

        assertThat(c.isDeleted()).isTrue();
        assertThat(c.isDeletedByModerator()).isFalse();
        verify(audit, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void deletingAReplyOnAPostDecrementsBothCounters() {
        Post post = new Post(me, party, "foto", List.of());
        post.assignIdForTesting(50);
        Comment top = Comment.onPost(organizer, post, null, "topo");
        top.assignIdForTesting(100);
        Comment reply = Comment.onPost(me, post, top, "resposta");
        reply.assignIdForTesting(101);
        when(comments.findByPublicId(reply.getPublicId())).thenReturn(Optional.of(reply));

        service.delete(principal(me), reply.getPublicId());

        verify(comments).incrementReplies(100L, -1);
        verify(posts).incrementComments(50L, -1);
    }

    @Test
    void deletingTwiceDoesNotDecrementAgain() {
        Comment top = Comment.onParty(organizer, party, null, "topo");
        top.assignIdForTesting(100);
        Comment reply = Comment.onParty(me, party, top, "resposta");
        reply.assignIdForTesting(101);
        reply.softDelete(NOW, false);
        when(comments.findByPublicId(reply.getPublicId())).thenReturn(Optional.of(reply));

        service.delete(principal(me), reply.getPublicId());

        verify(comments, never()).incrementReplies(anyLong(), anyInt());
    }

    @Test
    void restoringAHiddenCommentRestoresCountersAndTheFeedActivity() {
        Comment top = Comment.onParty(organizer, party, null, "topo");
        top.assignIdForTesting(100);
        Comment reply = Comment.onParty(me, party, top, "resposta");
        reply.assignIdForTesting(101);
        reply.assignCreatedAtForTesting(NOW.minus(Duration.ofHours(5)));
        reply.hideByReports(NOW);
        when(comments.findByPublicId(reply.getPublicId())).thenReturn(Optional.of(reply));

        boolean restored = service.restoreHidden(reply.getPublicId());

        assertThat(restored).isTrue();
        assertThat(reply.isDeleted()).isFalse();
        verify(comments).incrementReplies(eq(100L), eq(1));
        verify(events).publishEvent(new DomainEvent.CommentRestored(1L, 10L, 101L, NOW.minus(Duration.ofHours(5))));
    }

    @Test
    void commentOfAPartyRemovedByModerationIsNotFound() {
        party.removeByModeration("spam");
        Comment c = Comment.onParty(me, party, null, "texto");
        when(comments.findByPublicId(c.getPublicId())).thenReturn(Optional.of(c));

        assertThatThrownBy(() -> service.delete(principal(me), c.getPublicId()))
                .isInstanceOf(NotFoundException.class);
    }
}
