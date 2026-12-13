package com.findparty.api.service.mention;

import java.time.Duration;
import java.util.List;

import com.findparty.api.dto.response.common.MentionResponse;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.mention.Mention;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.mention.MentionRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.event.DomainEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.blockPolicy;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.user;
import static com.findparty.api.support.TestFixtures.visibility;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MentionServiceTest {

    @Mock MentionRepository mentions;
    @Mock UserRepository users;
    @Mock UserBlockRepository blocks;
    @Mock FollowRepository follows;
    @Mock ApplicationEventPublisher events;

    MentionService service;
    User author;
    User ana;
    User bia;
    Party party;

    @BeforeEach
    void setUp() {
        service = new MentionService(mentions, users, blockPolicy(blocks), visibility(blocks, follows), events);
        author = user(1, "autor", Role.USER);
        ana = user(5, "ana", Role.USER);
        bia = user(6, "bia", Role.USER);
        party = party(10, user(2, "dj", Role.ORGANIZER), NOW.plus(Duration.ofDays(1)), Duration.ofHours(4));
        lenient().when(mentions.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void mentionsInACommentAreSavedInTextOrderAndEachPersonIsNotified() {
        Comment comment = comment(author, "@Bia e @ana, bora?");
        when(users.findMentionable(List.of("bia", "ana"))).thenReturn(List.of(ana, bia));

        List<MentionResponse> result = service.syncComment(comment);

        assertThat(result).containsExactly(new MentionResponse("bia", "bia"), new MentionResponse("ana", "ana"));
        ArgumentCaptor<DomainEvent.UserMentioned> sent = ArgumentCaptor.forClass(DomainEvent.UserMentioned.class);
        verify(events, times(2)).publishEvent(sent.capture());
        assertThat(sent.getAllValues()).extracting(DomainEvent.UserMentioned::mentionedUserId).containsExactly(6L, 5L);
        assertThat(sent.getAllValues()).allSatisfy(e -> {
            assertThat(e.inPost()).isFalse();
            assertThat(e.targetPublicId()).isEqualTo(comment.getPublicId());
            assertThat(e.actorId()).isEqualTo(1L);
        });
    }

    @Test
    void peopleWhoBlockedEachOtherCannotMentionEachOther() {
        Comment comment = comment(author, "oi @ana");
        when(users.findMentionable(List.of("ana"))).thenReturn(List.of(ana));
        when(blocks.existsEitherWay(1L, 5L)).thenReturn(true);

        assertThat(service.syncComment(comment)).isEmpty();
        verify(mentions, never()).save(any());
        verify(events, never()).publishEvent(any());
    }

    @Test
    void unknownBannedOrDeletedAccountsAreNotMentioned() {
        Comment comment = comment(author, "oi @fantasma");
        when(users.findMentionable(List.of("fantasma"))).thenReturn(List.of());

        assertThat(service.syncComment(comment)).isEmpty();
        verify(mentions, never()).save(any());
    }

    @Test
    void theAuthorOfTheRepliedCommentGetsOnlyTheReplyNotificationNotADuplicateMention() {
        Comment top = comment(ana, "topo");
        Comment reply = Comment.onParty(author, party, top, "@ana concordo, @bia também");
        reply.assignIdForTesting(101);
        when(users.findMentionable(List.of("ana", "bia"))).thenReturn(List.of(ana, bia));

        assertThat(service.syncComment(reply)).hasSize(2);
        ArgumentCaptor<DomainEvent.UserMentioned> sent = ArgumentCaptor.forClass(DomainEvent.UserMentioned.class);
        verify(events).publishEvent(sent.capture());
        assertThat(sent.getValue().mentionedUserId()).isEqualTo(6L);
        // o aviso aponta para a conversa (o comentário de topo)
        assertThat(sent.getValue().targetPublicId()).isEqualTo(top.getPublicId());
    }

    @Test
    void editingKeepsTheMentionsThatStayRemovesTheOnesThatLeftAndNotifiesOnlyTheNewOnes() {
        Comment comment = comment(author, "@ana e @bia");
        Mention keptAna = Mention.inComment(comment, ana, "ana");
        User carla = user(7, "carla", Role.USER);
        Mention removedCarla = Mention.inComment(comment, carla, "carla");
        when(mentions.findByComment(100L)).thenReturn(List.of(keptAna, removedCarla));
        when(users.findMentionable(List.of("bia"))).thenReturn(List.of(bia));

        List<MentionResponse> result = service.syncComment(comment);

        assertThat(result).extracting(MentionResponse::username).containsExactly("ana", "bia");
        verify(mentions).delete(removedCarla);
        verify(mentions, never()).delete(keptAna);
        ArgumentCaptor<DomainEvent.UserMentioned> sent = ArgumentCaptor.forClass(DomainEvent.UserMentioned.class);
        verify(events).publishEvent(sent.capture());
        assertThat(sent.getValue().mentionedUserId()).isEqualTo(6L);
    }

    @Test
    void aMentionSurvivesAnEditAfterTheMentionedPersonChangesTheirUsername() {
        Comment comment = comment(author, "valeu @ana");
        ana.changeUsername("ana.nova", NOW);
        Mention old = Mention.inComment(comment, ana, "ana");
        when(mentions.findByComment(100L)).thenReturn(List.of(old));

        assertThat(service.syncComment(comment)).containsExactly(new MentionResponse("ana", "ana.nova"));
        verify(mentions, never()).delete(any());
        verify(events, never()).publishEvent(any());
    }

    @Test
    void writingThePersonByTheirNewUsernameReusesTheMentionInsteadOfRecreatingIt() {
        Comment comment = comment(author, "valeu @ana.nova");
        ana.changeUsername("ana.nova", NOW);
        Mention old = Mention.inComment(comment, ana, "ana");
        when(mentions.findByComment(100L)).thenReturn(List.of(old));
        when(users.findMentionable(List.of("ana.nova"))).thenReturn(List.of(ana));

        assertThat(service.syncComment(comment)).containsExactly(new MentionResponse("ana.nova", "ana.nova"));
        assertThat(old.getHandle()).isEqualTo("ana.nova");
        verify(mentions, never()).save(any());
        verify(mentions, never()).delete(any());
        verify(events, never()).publishEvent(any());
    }

    @Test
    void mentionInAPrivatePostOnlyNotifiesWhoCanSeeThePost() {
        author.setPrivateAccount(true);
        Post post = new Post(author, party, "@ana @bia", List.of());
        post.assignIdForTesting(300);
        when(users.findMentionable(List.of("ana", "bia"))).thenReturn(List.of(ana, bia));
        when(follows.existsByFollowerIdAndFolloweeId(5L, 1L)).thenReturn(true);

        assertThat(service.syncPost(post)).hasSize(2);
        ArgumentCaptor<DomainEvent.UserMentioned> sent = ArgumentCaptor.forClass(DomainEvent.UserMentioned.class);
        verify(events).publishEvent(sent.capture());
        assertThat(sent.getValue().mentionedUserId()).isEqualTo(5L);
        assertThat(sent.getValue().inPost()).isTrue();
        assertThat(sent.getValue().targetPublicId()).isEqualTo(post.getPublicId());
    }

    private Comment comment(User who, String text) {
        Comment comment = Comment.onParty(who, party, null, text);
        comment.assignIdForTesting(who == author ? 100 : 99);
        return comment;
    }
}
