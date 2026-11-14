package com.findparty.api.service.report;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.request.report.ReportDecisionRequest;
import com.findparty.api.dto.request.report.ReportRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.report.ReportResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.ReportMapper;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.report.Report;
import com.findparty.api.model.report.ReportStatus;
import com.findparty.api.model.report.ReportTargetType;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.comment.CommentRepository;
import com.findparty.api.repository.post.PostRepository;
import com.findparty.api.repository.report.ReportRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.util.TextUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Denúncias de festas, comentários e posts.
 * <ul>
 *   <li>Cada usuário denuncia um mesmo alvo uma vez; não dá para denunciar o próprio conteúdo.</li>
 *   <li>Comentários e posts com {@code app.reports.auto-hide-threshold} denúncias abertas são ocultados
 *       automaticamente até a decisão da moderação. Festas nunca são ocultadas automaticamente (apenas
 *       priorizadas na fila), pois um grupo poderia derrubar o evento de um concorrente.</li>
 *   <li>A decisão do ADMIN fecha todas as denúncias abertas do alvo: REMOVE_CONTENT remove o comentário/post
 *       ou cancela a festa publicada; DISMISS restaura o conteúdo ocultado automaticamente.</li>
 * </ul>
 */
@Service
public class ReportService {

    private static final Logger log = LoggerFactory.getLogger(ReportService.class);

    private final ReportRepository reports;
    private final CommentRepository comments;
    private final PostRepository posts;
    private final UserRepository users;
    private final PartyLookup partyLookup;
    private final ReportMapper mapper;
    private final ApplicationEventPublisher events;
    private final AppProperties props;
    private final Clock clock;

    public ReportService(ReportRepository reports, CommentRepository comments, PostRepository posts,
                         UserRepository users, PartyLookup partyLookup, ReportMapper mapper,
                         ApplicationEventPublisher events, AppProperties props, Clock clock) {
        this.reports = reports;
        this.comments = comments;
        this.posts = posts;
        this.users = users;
        this.partyLookup = partyLookup;
        this.mapper = mapper;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    public ReportResponse create(User me, ReportRequest req) {
        @Nullable Long ownerId = ownerOfVisibleTarget(req.targetType(), req.targetId());
        if (ownerId != null && ownerId.equals(me.getId())) {
            throw new BadRequestException("cannot-report-own", "Você não pode denunciar o próprio conteúdo");
        }
        if (reports.existsByReporterIdAndTargetTypeAndTargetPublicId(me.getId(), req.targetType(), req.targetId())) {
            throw new ConflictException("already-reported", "Você já denunciou este conteúdo");
        }
        Report report = reports.save(new Report(users.getReferenceById(me.getId()), req.targetType(), req.targetId(),
                ownerId, req.reason(), TextUtils.blankToNull(req.details())));
        autoHideIfNeeded(req.targetType(), req.targetId());
        return mapper.toOwnView(report);
    }

    @Transactional(readOnly = true)
    public PageResponse<ReportResponse> list(ReportStatus status, @Nullable ReportTargetType targetType,
                                             Pageable pageable) {
        Page<Report> page = reports.search(status, targetType == null ? "" : targetType.name(),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        Map<UUID, Long> openCounts = new HashMap<>();
        List<UUID> targetIds = page.getContent().stream().map(Report::getTargetPublicId).distinct().toList();
        if (!targetIds.isEmpty()) {
            for (Object[] row : reports.countOpenByTargets(targetIds)) {
                openCounts.put((UUID) row[0], ((Number) row[1]).longValue());
            }
        }
        return PageResponse.of(page, r -> mapper.toAdminView(r, openCounts.getOrDefault(r.getTargetPublicId(), 0L)));
    }

    @Transactional
    public ReportResponse decide(User admin, Long reportId, ReportDecisionRequest req) {
        Report report = reports.findById(reportId).orElseThrow(() -> new NotFoundException("Denúncia"));
        if (report.getStatus() != ReportStatus.OPEN) {
            throw new ConflictException("already-decided", "Esta denúncia já foi decidida");
        }
        ReportTargetType type = report.getTargetType();
        UUID targetId = report.getTargetPublicId();
        String note = req.note() == null ? "" : req.note().strip();
        Instant now = clock.instant();

        ReportStatus newStatus = switch (req.action()) {
            case REMOVE_CONTENT -> {
                removeContent(type, targetId, now);
                yield ReportStatus.RESOLVED;
            }
            case DISMISS -> {
                restoreContent(type, targetId);
                yield ReportStatus.DISMISSED;
            }
        };
        int closed = reports.closeAllForTarget(type, targetId, newStatus, users.getReferenceById(admin.getId()),
                note, now);
        log.info("Moderação: {} {} → {} ({} denúncias fechadas por {})", type, targetId, newStatus, closed, admin.getId());
        Report reloaded = reports.findById(reportId).orElseThrow(() -> new NotFoundException("Denúncia"));
        return mapper.toAdminView(reloaded, 0L);
    }

    /** Valida que o alvo existe e está visível; retorna o id interno do autor/organizador (ou null). */
    private @Nullable Long ownerOfVisibleTarget(ReportTargetType type, UUID targetId) {
        return switch (type) {
            case PARTY -> {
                Party party = partyLookup.requirePublic(targetId);
                yield party.getOrganizer() == null ? null : party.getOrganizer().getId();
            }
            case COMMENT -> {
                Comment c = comments.findByPublicId(targetId)
                        .filter(x -> !x.isDeleted() && x.targetParty().getStatus().isPublic())
                        .orElseThrow(() -> new NotFoundException("Comentário"));
                yield c.getAuthor().getId();
            }
            case POST -> {
                Post p = posts.findActiveByPublicId(targetId)
                        .filter(x -> x.getParty().getStatus().isPublic())
                        .orElseThrow(() -> new NotFoundException("Post"));
                yield p.getAuthor().getId();
            }
        };
    }

    private void autoHideIfNeeded(ReportTargetType type, UUID targetId) {
        if (type == ReportTargetType.PARTY) {
            return;
        }
        long open = reports.countByTargetTypeAndTargetPublicIdAndStatus(type, targetId, ReportStatus.OPEN);
        if (open < props.reports().autoHideThreshold()) {
            return;
        }
        Instant now = clock.instant();
        if (type == ReportTargetType.COMMENT) {
            comments.findByPublicId(targetId).filter(c -> !c.isDeleted()).ifPresent(c -> {
                c.hideByReports(now);
                events.publishEvent(new DomainEvent.CommentRemoved(c.getAuthor().getId(), c.targetParty().getId(), c.getId()));
                log.info("Comentário {} ocultado automaticamente ({} denúncias)", targetId, open);
            });
        } else {
            posts.findActiveByPublicId(targetId).ifPresent(p -> {
                p.hideByReports(now);
                events.publishEvent(new DomainEvent.PostRemoved(p.getAuthor().getId(), p.getParty().getId(), p.getId()));
                log.info("Post {} ocultado automaticamente ({} denúncias)", targetId, open);
            });
        }
    }

    private void removeContent(ReportTargetType type, UUID targetId, Instant now) {
        switch (type) {
            case COMMENT -> comments.findByPublicId(targetId).ifPresent(c -> {
                if (!c.isDeleted()) {
                    c.softDelete(now, true);
                    events.publishEvent(new DomainEvent.CommentRemoved(c.getAuthor().getId(), c.targetParty().getId(), c.getId()));
                }
            });
            case POST -> posts.findByPublicId(targetId).ifPresent(p -> {
                if (!p.isDeleted()) {
                    p.softDelete(now);
                    events.publishEvent(new DomainEvent.PostRemoved(p.getAuthor().getId(), p.getParty().getId(), p.getId()));
                }
            });
            case PARTY -> {
                Party party = partyLookup.requireAny(targetId);
                if (party.getStatus() == PartyStatus.PUBLICADA) {
                    party.cancel("Removida pela moderação");
                } else if (party.getStatus() != PartyStatus.CANCELADA) {
                    throw new ConflictException("party-not-removable",
                            "Só festas publicadas podem ser removidas pela moderação; edite a festa como ADMIN");
                }
            }
        }
    }

    private void restoreContent(ReportTargetType type, UUID targetId) {
        switch (type) {
            case COMMENT -> comments.findByPublicId(targetId).ifPresent(Comment::restoreFromReports);
            case POST -> posts.findByPublicId(targetId).ifPresent(Post::restoreFromReports);
            case PARTY -> {
                // festas nunca são ocultadas automaticamente: nada a restaurar
            }
        }
    }
}
