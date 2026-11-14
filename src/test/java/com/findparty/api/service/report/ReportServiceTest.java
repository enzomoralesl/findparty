package com.findparty.api.service.report;

import java.time.Duration;
import java.util.Optional;

import com.findparty.api.dto.request.report.ReportDecisionRequest;
import com.findparty.api.dto.request.report.ReportRequest;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.mapper.ReportMapper;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.report.Report;
import com.findparty.api.model.report.ReportReason;
import com.findparty.api.model.report.ReportStatus;
import com.findparty.api.model.report.ReportTargetType;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.comment.CommentRepository;
import com.findparty.api.repository.post.PostRepository;
import com.findparty.api.repository.report.ReportRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.party.PartyLookup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.props;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** props() configura auto-hide com 3 denúncias. */
@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    @Mock ReportRepository reports;
    @Mock CommentRepository comments;
    @Mock PostRepository posts;
    @Mock UserRepository users;
    @Mock PartyLookup partyLookup;
    @Mock ReportMapper mapper;
    @Mock ApplicationEventPublisher events;

    ReportService service;
    User me;
    User author;
    Party party;
    Comment comment;

    @BeforeEach
    void setUp() {
        service = new ReportService(reports, comments, posts, users, partyLookup, mapper, events, props(), fixedClock());
        me = user(1, "me", Role.USER);
        author = user(2, "author", Role.USER);
        party = party(10, user(3, "org", Role.ORGANIZER), NOW.plus(Duration.ofDays(1)), Duration.ofHours(4));
        comment = Comment.onParty(author, party, null, "spam spam");
        comment.assignIdForTesting(100);
    }

    private ReportRequest reportComment() {
        return new ReportRequest(ReportTargetType.COMMENT, comment.getPublicId(), ReportReason.SPAM, null);
    }

    @Test
    void cannotReportOwnContent() {
        when(comments.findByPublicId(comment.getPublicId())).thenReturn(Optional.of(comment));

        assertThatThrownBy(() -> service.create(author, reportComment())).isInstanceOf(BadRequestException.class);
        verify(reports, never()).save(any());
    }

    @Test
    void cannotReportTwice() {
        when(comments.findByPublicId(comment.getPublicId())).thenReturn(Optional.of(comment));
        when(reports.existsByReporterIdAndTargetTypeAndTargetPublicId(1L, ReportTargetType.COMMENT, comment.getPublicId()))
                .thenReturn(true);

        assertThatThrownBy(() -> service.create(me, reportComment())).isInstanceOf(ConflictException.class);
    }

    @Test
    void commentIsAutoHiddenAtThreshold() {
        when(comments.findByPublicId(comment.getPublicId())).thenReturn(Optional.of(comment));
        when(users.getReferenceById(1L)).thenReturn(me);
        when(reports.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(reports.countByTargetTypeAndTargetPublicIdAndStatus(ReportTargetType.COMMENT, comment.getPublicId(),
                ReportStatus.OPEN)).thenReturn(3L);

        service.create(me, reportComment());

        assertThat(comment.isDeleted()).isTrue();
        assertThat(comment.isHiddenByReports()).isTrue();
        verify(events).publishEvent(any(DomainEvent.CommentRemoved.class));
    }

    @Test
    void belowThresholdKeepsCommentVisible() {
        when(comments.findByPublicId(comment.getPublicId())).thenReturn(Optional.of(comment));
        when(users.getReferenceById(1L)).thenReturn(me);
        when(reports.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(reports.countByTargetTypeAndTargetPublicIdAndStatus(any(), any(), any())).thenReturn(2L);

        service.create(me, reportComment());

        assertThat(comment.isDeleted()).isFalse();
    }

    @Test
    void dismissRestoresAutoHiddenComment() {
        comment.hideByReports(NOW);
        Report report = new Report(me, ReportTargetType.COMMENT, comment.getPublicId(), 2L, ReportReason.SPAM, null);
        report.assignIdForTesting(7);
        User admin = user(9, "admin", Role.ADMIN);
        when(reports.findById(7L)).thenReturn(Optional.of(report));
        when(comments.findByPublicId(comment.getPublicId())).thenReturn(Optional.of(comment));
        when(users.getReferenceById(9L)).thenReturn(admin);

        service.decide(admin, 7L, new ReportDecisionRequest(ReportDecisionRequest.Action.DISMISS, "ok"));

        assertThat(comment.isDeleted()).isFalse();
        verify(reports).closeAllForTarget(eq(ReportTargetType.COMMENT), eq(comment.getPublicId()),
                eq(ReportStatus.DISMISSED), eq(admin), eq("ok"), any());
    }

    @Test
    void partiesAreNeverAutoHidden() {
        Party p = party(11, author, NOW.plus(Duration.ofDays(1)), Duration.ofHours(4));
        when(partyLookup.requirePublic(p.getPublicId())).thenReturn(p);
        when(users.getReferenceById(1L)).thenReturn(me);
        when(reports.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.create(me, new ReportRequest(ReportTargetType.PARTY, p.getPublicId(), ReportReason.SCAM, "golpe"));

        verify(reports, never()).countByTargetTypeAndTargetPublicIdAndStatus(any(), any(), any());
        verify(users, never()).findById(anyLong());
    }
}
