package com.findparty.api.service.report;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.request.report.ReportDecisionRequest;
import com.findparty.api.dto.request.report.ReportRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.report.ReportResponse.ReportedContent;
import com.findparty.api.dto.response.report.ReportResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.ReportMapper;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.rating.Rating;
import com.findparty.api.model.report.Report;
import com.findparty.api.model.report.ReportStatus;
import com.findparty.api.model.report.ReportTargetType;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.comment.CommentRepository;
import com.findparty.api.repository.post.PostRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.report.ReportRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.ContentVisibilityPolicy;
import com.findparty.api.security.ContentVisibilityPolicy.Viewer;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.comment.CommentService;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.service.party.PartyService;
import com.findparty.api.service.post.PostService;
import com.findparty.api.service.rating.RatingService;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.service.user.EmailVerificationPolicy;
import com.findparty.api.util.TextUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Denúncias de festas, comentários, posts e avaliações.
 * <ul>
 *   <li>Cada usuário denuncia um mesmo alvo uma vez; não dá para denunciar o próprio conteúdo.</li>
 *   <li>Comentários e posts são ocultados automaticamente, até a decisão da moderação, quando somam
 *       {@code app.reports.auto-hide-threshold} denúncias abertas de contas com pelo menos
 *       {@code app.reports.min-reporter-account-age}. Contas recém-criadas não derrubam conteúdo em grupo.</li>
 *   <li>Festas e avaliações nunca são ocultadas automaticamente, só priorizadas na fila: um grupo poderia
 *       tirar do ar o evento de um concorrente, e um organizador poderia esconder as avaliações ruins.</li>
 *   <li>A decisão do ADMIN fecha todas as denúncias abertas do alvo. REMOVE_CONTENT remove o comentário, o
 *       post ou a avaliação, ou retira a festa do ar (status REMOVIDA). DISMISS restaura o que foi ocultado
 *       automaticamente. Toda decisão entra na auditoria.</li>
 * </ul>
 */
@Service
public class ReportService {

    private static final Logger log = LoggerFactory.getLogger(ReportService.class);

    private final ReportRepository reports;
    private final CommentRepository comments;
    private final PostRepository posts;
    private final RatingRepository ratings;
    private final PartyLookup partyLookup;
    private final PartyService partyService;
    private final CommentService commentService;
    private final PostService postService;
    private final RatingService ratingService;
    private final CurrentUserService currentUser;
    private final EmailVerificationPolicy emailPolicy;
    private final ContentVisibilityPolicy visibility;
    private final AuditService audit;
    private final ReportMapper mapper;
    private final AppProperties props;
    private final Clock clock;

    public ReportService(ReportRepository reports, CommentRepository comments, PostRepository posts,
                         RatingRepository ratings, PartyLookup partyLookup, PartyService partyService,
                         CommentService commentService, PostService postService, RatingService ratingService,
                         CurrentUserService currentUser, EmailVerificationPolicy emailPolicy,
                         ContentVisibilityPolicy visibility, AuditService audit, ReportMapper mapper,
                         AppProperties props, Clock clock) {
        this.visibility = visibility;
        this.reports = reports;
        this.comments = comments;
        this.posts = posts;
        this.ratings = ratings;
        this.partyLookup = partyLookup;
        this.partyService = partyService;
        this.commentService = commentService;
        this.postService = postService;
        this.ratingService = ratingService;
        this.currentUser = currentUser;
        this.emailPolicy = emailPolicy;
        this.audit = audit;
        this.mapper = mapper;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    public ReportResponse create(AuthenticatedUser principal, ReportRequest req) {
        User me = currentUser.require(principal);
        emailPolicy.requireVerified(me);
        @Nullable Long ownerId = ownerOfVisibleTarget(req.targetType(), req.targetId(), visibility.viewerOf(me));
        if (ownerId != null && ownerId.equals(me.getId())) {
            throw new BadRequestException("cannot-report-own", "Você não pode denunciar o próprio conteúdo");
        }
        if (reports.existsByReporterIdAndTargetTypeAndTargetPublicId(me.getId(), req.targetType(), req.targetId())) {
            throw new ConflictException("already-reported", "Você já denunciou este conteúdo");
        }
        Report report = reports.saveAndFlush(new Report(me, req.targetType(), req.targetId(), ownerId, req.reason(),
                TextUtils.blankToNull(req.details())));
        autoHideIfNeeded(req.targetType(), req.targetId());
        return mapper.toOwnView(report);
    }

    @Transactional(readOnly = true)
    public PageResponse<ReportResponse> list(ReportStatus status, @Nullable ReportTargetType targetType,
                                             Pageable pageable) {
        Page<Report> page = reports.search(status, targetType == null ? "" : targetType.name(), pageable);
        Map<UUID, Long> openCounts = new HashMap<>();
        List<UUID> targetIds = page.getContent().stream().map(Report::getTargetPublicId).distinct().toList();
        if (!targetIds.isEmpty()) {
            for (Object[] row : reports.countOpenByTargets(targetIds)) {
                openCounts.put((UUID) row[0], ((Number) row[1]).longValue());
            }
        }
        Map<UUID, ReportedContent> contents = contentsOf(page.getContent());
        return PageResponse.of(page, r -> mapper.toAdminView(r, openCounts.getOrDefault(r.getTargetPublicId(), 0L),
                contents.get(r.getTargetPublicId())));
    }

    @Transactional
    public ReportResponse decide(AuthenticatedUser principal, Long reportId, ReportDecisionRequest req) {
        User admin = currentUser.require(principal);
        Report report = reports.findById(reportId).orElseThrow(() -> new NotFoundException("Denúncia"));
        if (report.getStatus() != ReportStatus.OPEN) {
            throw new ConflictException("already-decided", "Esta denúncia já foi decidida");
        }
        ReportTargetType type = report.getTargetType();
        UUID targetId = report.getTargetPublicId();
        String note = req.note() == null ? "" : req.note().strip();

        ReportStatus newStatus = switch (req.action()) {
            case REMOVE_CONTENT -> {
                removeContent(type, targetId, note, admin);
                yield ReportStatus.RESOLVED;
            }
            case DISMISS -> {
                restoreContent(type, targetId);
                audit.record(admin, ModerationActionType.REPORTS_DISMISSED, type.name(), targetId, note);
                yield ReportStatus.DISMISSED;
            }
        };
        int closed = reports.closeAllForTarget(type, targetId, newStatus, admin, note, clock.instant());
        log.info("Moderação: {} {} → {} ({} denúncias fechadas por {})", type, targetId, newStatus, closed, admin.getId());
        Report reloaded = reports.findById(reportId).orElseThrow(() -> new NotFoundException("Denúncia"));
        return mapper.toAdminView(reloaded, 0L, contentsOf(List.of(reloaded)).get(targetId));
    }

    /**
     * O conteúdo denunciado, com uma consulta por tipo. Inclui o que está oculto ou removido: quem modera precisa
     * ler o que vai julgar, e as rotas públicas desse conteúdo respondem 404.
     */
    private Map<UUID, ReportedContent> contentsOf(List<Report> page) {
        Map<ReportTargetType, Set<UUID>> ids = page.stream().collect(Collectors.groupingBy(Report::getTargetType,
                Collectors.mapping(Report::getTargetPublicId, Collectors.toSet())));
        Map<UUID, ReportedContent> contents = new HashMap<>();
        ids.forEach((type, targets) -> {
            switch (type) {
                case PARTY -> partyLookup.findAll(targets).forEach(p -> contents.put(p.getPublicId(), mapper.toContent(p)));
                case COMMENT -> comments.findByPublicIdIn(targets)
                        .forEach(c -> contents.put(c.getPublicId(), mapper.toContent(c)));
                case POST -> posts.findByPublicIdIn(targets).forEach(p -> contents.put(p.getPublicId(), mapper.toContent(p)));
                case RATING -> ratings.findByPublicIdIn(targets)
                        .forEach(r -> contents.put(r.getPublicId(), mapper.toContent(r)));
            }
        });
        return contents;
    }

    /**
     * Valida que o alvo existe e que quem denuncia consegue vê-lo (ContentVisibilityPolicy: conta banida e
     * conta privada); retorna o id interno do autor ou organizador (ou null).
     */
    private @Nullable Long ownerOfVisibleTarget(ReportTargetType type, UUID targetId, Viewer viewer) {
        return switch (type) {
            case PARTY -> {
                Party party = partyLookup.requirePublic(targetId);
                yield party.getOrganizer() == null ? null : party.getOrganizer().getId();
            }
            case COMMENT -> {
                Comment c = comments.findByPublicId(targetId)
                        .filter(x -> !x.isDeleted() && x.targetParty().getStatus().isPublic())
                        .filter(x -> visibility.canSeeComment(x, viewer))
                        .orElseThrow(() -> new NotFoundException("Comentário"));
                yield c.getAuthor().getId();
            }
            case POST -> {
                Post p = posts.findActiveByPublicId(targetId)
                        .filter(x -> x.getParty().getStatus().isPublic())
                        .filter(x -> visibility.canSeePost(x, viewer))
                        .orElseThrow(() -> new NotFoundException("Post"));
                yield p.getAuthor().getId();
            }
            case RATING -> {
                Rating r = ratings.findByPublicId(targetId)
                        .filter(x -> x.getParty().getStatus().isPublic())
                        .filter(x -> visibility.canSeeRating(x, viewer))
                        .orElseThrow(() -> new NotFoundException("Avaliação"));
                yield r.getUser().getId();
            }
        };
    }

    private void autoHideIfNeeded(ReportTargetType type, UUID targetId) {
        if (type != ReportTargetType.COMMENT && type != ReportTargetType.POST) {
            return;
        }
        Instant reporterCreatedUntil = clock.instant().minus(props.reports().minReporterAccountAge());
        long qualified = reports.countQualifiedOpen(type, targetId, reporterCreatedUntil);
        if (qualified < props.reports().autoHideThreshold()) {
            return;
        }
        boolean hidden = type == ReportTargetType.COMMENT
                ? commentService.hideByReports(targetId)
                : postService.hideByReports(targetId);
        if (hidden) {
            log.info("{} {} ocultado automaticamente ({} denúncias qualificadas)", type, targetId, qualified);
        }
    }

    private void removeContent(ReportTargetType type, UUID targetId, String note, User admin) {
        ModerationActionType action = switch (type) {
            case COMMENT -> {
                commentService.removeByModeration(targetId);
                yield ModerationActionType.COMMENT_REMOVED;
            }
            case POST -> {
                postService.removeByModeration(targetId);
                yield ModerationActionType.POST_REMOVED;
            }
            case RATING -> {
                ratingService.removeByModeration(targetId);
                yield ModerationActionType.RATING_REMOVED;
            }
            case PARTY -> {
                partyService.removeByModeration(targetId, note.isEmpty() ? "Removida pela moderação" : note, admin);
                yield ModerationActionType.PARTY_REMOVED;
            }
        };
        audit.record(admin, action, type.name(), targetId, note.isEmpty() ? "denúncia aceita" : note);
    }

    private void restoreContent(ReportTargetType type, UUID targetId) {
        switch (type) {
            case COMMENT -> commentService.restoreHidden(targetId);
            case POST -> postService.restoreHidden(targetId);
            case PARTY, RATING -> {
                // festas e avaliações nunca são ocultadas automaticamente: nada a restaurar
            }
        }
    }
}
