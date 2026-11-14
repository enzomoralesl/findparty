package com.findparty.api.service.comment;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.dto.request.comment.CommentRequest;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.mapper.CommentMapper;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.comment.CommentRepository;
import com.findparty.api.repository.post.PostRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.ResourceAuthorization;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.service.post.PostService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CommentServiceTest {

    @Mock CommentRepository comments;
    @Mock PostRepository posts;
    @Mock UserRepository users;
    @Mock PartyLookup lookup;
    @Mock PostService postService;
    @Mock CommentMapper mapper;
    @Mock ApplicationEventPublisher events;

    CommentService service;
    User me;
    User organizer;
    Party party;
    UUID partyId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new CommentService(comments, posts, users, lookup, postService, new ResourceAuthorization(), mapper,
                events, fixedClock());
        me = user(1, "me", Role.USER);
        organizer = user(2, "org", Role.ORGANIZER);
        party = party(10, organizer, NOW.plus(Duration.ofDays(1)), Duration.ofHours(4));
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

        assertThatThrownBy(() -> service.commentOnParty(me, partyId, new CommentRequest("oi", replyId)))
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

        assertThatThrownBy(() -> service.commentOnParty(me, partyId, new CommentRequest("oi", top.getPublicId())))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void strangerCannotDeleteComment() {
        Comment c = Comment.onParty(organizer, party, null, "texto");
        c.assignIdForTesting(100);
        when(comments.findByPublicId(c.getPublicId())).thenReturn(Optional.of(c));
        User stranger = user(3, "x", Role.USER);

        assertThatThrownBy(() -> service.delete(stranger, c.getPublicId())).isInstanceOf(ForbiddenActionException.class);
    }

    @Test
    void organizerDeletesAsModerator() {
        Comment c = Comment.onParty(me, party, null, "texto");
        c.assignIdForTesting(100);
        when(comments.findByPublicId(c.getPublicId())).thenReturn(Optional.of(c));

        service.delete(organizer, c.getPublicId());

        assertThat(c.isDeleted()).isTrue();
        assertThat(c.isDeletedByModerator()).isTrue();
    }
}
