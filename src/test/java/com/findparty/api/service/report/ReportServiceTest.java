package com.findparty.api.service.report;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.dto.request.report.ReportDecisionRequest;
import com.findparty.api.dto.request.report.ReportRequest;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.ReportMapper;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.rating.Rating;
import com.findparty.api.model.report.Report;
import com.findparty.api.model.report.ReportReason;
import com.findparty.api.model.report.ReportStatus;
import com.findparty.api.model.report.ReportTargetType;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.comment.CommentRepository;
import com.findparty.api.repository.post.PostRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.report.ReportRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.comment.CommentService;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.service.party.PartyService;
import com.findparty.api.service.post.PostService;
import com.findparty.api.service.rating.RatingService;
import com.findparty.api.service.user.EmailVerificationPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.currentUser;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.party;
import static com.findparty.api.support.TestFixtures.principal;
import static com.findparty.api.support.TestFixtures.props;
import static com.findparty.api.support.TestFixtures.user;
import static com.findparty.api.support.TestFixtures.visibility;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** props() configura a auto-ocultação com 3 denúncias de contas com pelo menos 7 dias. */
@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    @Mock ReportRepository reports;
    @Mock CommentRepository comments;
    @Mock PostRepository posts;
    @Mock RatingRepository ratings;
    @Mock PartyLookup partyLookup;
    @Mock PartyService partyService;
    @Mock CommentService commentService;
    @Mock PostService postService;
    @Mock RatingService ratingService;
    @Mock EmailVerificationPolicy emailPolicy;
    @Mock UserBlockRepository blocks;
    @Mock FollowRepository follows;
    @Mock AuditService audit;
    @Mock ReportMapper mapper;

    ReportService service;
    User me;
    User author;
    User admin;
    Party party;
    Comment comment;

    @BeforeEach
    void setUp() {
        me = user(1, "me", Role.USER);
        author = user(2, "author", Role.USER);
        admin = user(9, "admin", Role.ADMIN);
        party = party(10, user(3, "org", Role.ORGANIZER), NOW.plus(Duration.ofDays(1)), Duration.ofHours(4));
        comment = Comment.onParty(author, party, null, "spam spam");
        comment.assignIdForTesting(100);
        service = new ReportService(reports, comments, posts, ratings, partyLookup, partyService, commentService,
                postService, ratingService, currentUser(me, author, admin), emailPolicy, visibility(blocks, follows),
                audit, mapper, props(), fixedClock());
    }

    private ReportRequest reportComment() {
        return new ReportRequest(ReportTargetType.COMMENT, comment.getPublicId(), ReportReason.SPAM, null);
    }

    private Report openReport(ReportTargetType type, UUID targetId) {
        Report report = new Report(me, type, targetId, 2L, ReportReason.SPAM, null);
        report.assignIdForTesting(7);
        when(reports.findById(7L)).thenReturn(Optional.of(report));
        return report;
    }

    @Test
    void cannotReportOwnContent() {
        when(comments.findByPublicId(comment.getPublicId())).thenReturn(Optional.of(comment));

        assertThatThrownBy(() -> service.create(principal(author), reportComment()))
                .isInstanceOf(BadRequestException.class);
        verify(reports, never()).saveAndFlush(any());
    }

    @Test
    void cannotReportTwice() {
        when(comments.findByPublicId(comment.getPublicId())).thenReturn(Optional.of(comment));
        when(reports.existsByReporterIdAndTargetTypeAndTargetPublicId(1L, ReportTargetType.COMMENT, comment.getPublicId()))
                .thenReturn(true);

        assertThatThrownBy(() -> service.create(principal(me), reportComment())).isInstanceOf(ConflictException.class);
    }

    @Test
    void cannotReportContentOfAPartyRemovedByModeration() {
        party.removeByModeration("spam");
        when(comments.findByPublicId(comment.getPublicId())).thenReturn(Optional.of(comment));

        assertThatThrownBy(() -> service.create(principal(me), reportComment())).isInstanceOf(NotFoundException.class);
    }

    @Test
    void commentIsAutoHiddenWhenQualifiedReportsReachTheThreshold() {
        when(comments.findByPublicId(comment.getPublicId())).thenReturn(Optional.of(comment));
        when(reports.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(reports.countQualifiedOpen(ReportTargetType.COMMENT, comment.getPublicId(), NOW.minus(Duration.ofDays(7))))
                .thenReturn(3L);

        service.create(principal(me), reportComment());

        verify(commentService).hideByReports(comment.getPublicId());
    }

    @Test
    void reportsFromNewAccountsDoNotCountTowardsAutoHide() {
        // três denúncias abertas, mas só duas de contas com mais de 7 dias: é isso que a consulta devolve
        when(comments.findByPublicId(comment.getPublicId())).thenReturn(Optional.of(comment));
        when(reports.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(reports.countQualifiedOpen(any(), any(), any())).thenReturn(2L);

        service.create(principal(me), reportComment());

        verify(commentService, never()).hideByReports(any());
    }

    @Test
    void partiesAreNeverAutoHidden() {
        Party p = party(11, author, NOW.plus(Duration.ofDays(1)), Duration.ofHours(4));
        when(partyLookup.requirePublic(p.getPublicId())).thenReturn(p);
        when(reports.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        service.create(principal(me), new ReportRequest(ReportTargetType.PARTY, p.getPublicId(), ReportReason.SCAM, "golpe"));

        verify(reports, never()).countQualifiedOpen(any(), any(), any());
        verifyNoInteractions(partyService);
    }

    @Test
    void ratingsCanBeReportedButAreNeverAutoHidden() {
        Rating rating = new Rating(author, party, 1, "ofensa");
        when(ratings.findByPublicId(rating.getPublicId())).thenReturn(Optional.of(rating));
        when(reports.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        service.create(principal(me),
                new ReportRequest(ReportTargetType.RATING, rating.getPublicId(), ReportReason.SPAM, null));

        verify(reports).saveAndFlush(any());
        verify(reports, never()).countQualifiedOpen(any(), any(), any());
        verifyNoInteractions(ratingService);
    }

    @Test
    void dismissRestoresAutoHiddenCommentAndIsAudited() {
        openReport(ReportTargetType.COMMENT, comment.getPublicId());

        service.decide(principal(admin), 7L, new ReportDecisionRequest(ReportDecisionRequest.Action.DISMISS, "ok"));

        verify(commentService).restoreHidden(comment.getPublicId());
        verify(audit).record(admin, ModerationActionType.REPORTS_DISMISSED, "COMMENT", comment.getPublicId(), "ok");
        verify(reports).closeAllForTarget(eq(ReportTargetType.COMMENT), eq(comment.getPublicId()),
                eq(ReportStatus.DISMISSED), eq(admin), eq("ok"), any());
    }

    @Test
    void removingAReportedPartyTakesItDownInsteadOfCancelling() {
        openReport(ReportTargetType.PARTY, party.getPublicId());

        service.decide(principal(admin), 7L,
                new ReportDecisionRequest(ReportDecisionRequest.Action.REMOVE_CONTENT, "evento falso"));

        verify(partyService).removeByModeration(party.getPublicId(), "evento falso", admin);
        verify(audit).record(admin, ModerationActionType.PARTY_REMOVED, "PARTY", party.getPublicId(), "evento falso");
        verify(reports).closeAllForTarget(eq(ReportTargetType.PARTY), eq(party.getPublicId()),
                eq(ReportStatus.RESOLVED), eq(admin), eq("evento falso"), any());
    }

    @Test
    void removingAReportedRatingDelegatesToTheRatingService() {
        UUID ratingId = UUID.randomUUID();
        openReport(ReportTargetType.RATING, ratingId);

        service.decide(principal(admin), 7L, new ReportDecisionRequest(ReportDecisionRequest.Action.REMOVE_CONTENT, null));

        verify(ratingService).removeByModeration(ratingId);
        verify(audit).record(admin, ModerationActionType.RATING_REMOVED, "RATING", ratingId, "denúncia aceita");
    }

    @Test
    void decidedReportCannotBeDecidedAgain() {
        Report report = openReport(ReportTargetType.COMMENT, comment.getPublicId());
        ReflectionTestUtils.setField(report, "status", ReportStatus.RESOLVED);

        assertThatThrownBy(() -> service.decide(principal(admin), 7L,
                new ReportDecisionRequest(ReportDecisionRequest.Action.DISMISS, null)))
                .isInstanceOf(ConflictException.class);
        verifyNoInteractions(commentService);
    }
}
