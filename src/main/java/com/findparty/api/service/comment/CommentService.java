package com.findparty.api.service.comment;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.findparty.api.dto.request.comment.CommentRequest;
import com.findparty.api.dto.request.comment.CommentUpdateRequest;
import com.findparty.api.dto.response.comment.CommentResponse;
import com.findparty.api.dto.response.common.MentionResponse;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.CommentMapper;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.comment.CommentRepository;
import com.findparty.api.repository.post.PostRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.BlockPolicy;
import com.findparty.api.security.ContentModerationPolicy;
import com.findparty.api.security.ContentVisibilityPolicy;
import com.findparty.api.security.ContentVisibilityPolicy.Viewer;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.mention.MentionService;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.service.post.PostService;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.service.user.EmailVerificationPolicy;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Comentários em festas e em posts, com respostas de 1 nível. Quem comenta, edita e remove é decidido pelas
 * políticas de {@code security/}: {@link BlockPolicy} (quem foi bloqueado não comenta no que pertence a quem
 * bloqueou), {@link ContentModerationPolicy} (edição e remoção) e {@link ContentVisibilityPolicy} (o que
 * cada um vê nas listagens).
 *
 * <p>{@code reply_count} e {@code comment_count} contam só o que está no ar: diminuem na remoção e voltam
 * quando um comentário oculto por denúncias é restaurado.
 */
@Service
public class CommentService {

    static final int PREVIEW_REPLIES = 2;
    static final String AUDIT_TARGET = "COMMENT";

    private final CommentRepository comments;
    private final PostRepository posts;
    private final PartyLookup lookup;
    private final PostService postService;
    private final BlockPolicy blocks;
    private final ContentModerationPolicy moderation;
    private final ContentVisibilityPolicy visibility;
    private final CurrentUserService currentUser;
    private final EmailVerificationPolicy emailPolicy;
    private final AuditService audit;
    private final CommentMapper mapper;
    private final MentionService mentions;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public CommentService(CommentRepository comments, PostRepository posts, PartyLookup lookup,
                          PostService postService, BlockPolicy blocks, ContentModerationPolicy moderation,
                          ContentVisibilityPolicy visibility, CurrentUserService currentUser,
                          EmailVerificationPolicy emailPolicy, AuditService audit, CommentMapper mapper,
                          MentionService mentions, ApplicationEventPublisher events, Clock clock) {
        this.comments = comments;
        this.posts = posts;
        this.lookup = lookup;
        this.postService = postService;
        this.blocks = blocks;
        this.moderation = moderation;
        this.visibility = visibility;
        this.currentUser = currentUser;
        this.emailPolicy = emailPolicy;
        this.audit = audit;
        this.mapper = mapper;
        this.mentions = mentions;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public CommentResponse commentOnParty(AuthenticatedUser principal, UUID partyId, CommentRequest req) {
        User me = currentUser.require(principal);
        emailPolicy.requireVerified(me);
        Party party = lookup.requirePublic(partyId);
        Comment parent = resolveParent(req.parentId(), party, null);
        blocks.requireNotBlockedBy(me, party.getOrganizer(), parent == null ? null : parent.getAuthor());
        Comment comment = comments.save(Comment.onParty(me, party, parent, req.text().strip()));
        afterCreate(me, comment, parent, party);
        return mapper.toResponse(comment, mentions.syncComment(comment));
    }

    @Transactional
    public CommentResponse commentOnPost(AuthenticatedUser principal, UUID postId, CommentRequest req) {
        User me = currentUser.require(principal);
        emailPolicy.requireVerified(me);
        Post post = postService.requireVisible(postId, me);
        Comment parent = resolveParent(req.parentId(), null, post);
        blocks.requireNotBlockedBy(me, post.getAuthor(), post.getParty().getOrganizer(),
                parent == null ? null : parent.getAuthor());
        Comment comment = comments.save(Comment.onPost(me, post, parent, req.text().strip()));
        posts.incrementComments(post.getId(), 1);
        afterCreate(me, comment, parent, post.getParty());
        return mapper.toResponse(comment, mentions.syncComment(comment));
    }

    @Transactional(readOnly = true)
    public PageResponse<CommentResponse> listForParty(UUID partyId, @Nullable AuthenticatedUser viewerPrincipal,
                                                      Pageable pageable) {
        Party party = lookup.requirePublic(partyId);
        Viewer viewer = viewer(viewerPrincipal);
        return withReplyPreview(comments.findTopLevelByParty(party.getId(), viewer.seesBanned(),
                viewer.blockFilterId(), pageable), viewer);
    }

    @Transactional(readOnly = true)
    public PageResponse<CommentResponse> listForPost(UUID postId, @Nullable AuthenticatedUser viewerPrincipal,
                                                     Pageable pageable) {
        Viewer viewer = viewer(viewerPrincipal);
        Post post = postService.requireVisible(postId, viewer.user());
        return withReplyPreview(comments.findTopLevelByPost(post.getId(), viewer.seesBanned(),
                viewer.blockFilterId(), pageable), viewer);
    }

    /** Abre a conversa a partir de um aviso ou de uma denúncia, sem procurar o comentário na lista. */
    @Transactional(readOnly = true)
    public CommentResponse get(UUID commentId, @Nullable AuthenticatedUser viewerPrincipal) {
        Viewer viewer = viewer(viewerPrincipal);
        Comment comment = requireVisible(commentId, viewer);
        if (comment.getPost() != null && !visibility.canSeePost(comment.getPost(), viewer)) {
            throw new NotFoundException("Comentário");
        }
        return withReplyPreview(new PageImpl<>(List.of(comment)), viewer).content().getFirst();
    }

    @Transactional(readOnly = true)
    public PageResponse<CommentResponse> replies(UUID commentId, @Nullable AuthenticatedUser viewerPrincipal,
                                                 Pageable pageable) {
        Viewer viewer = viewer(viewerPrincipal);
        Comment parent = requireVisible(commentId, viewer);
        Page<Comment> page = comments.findReplies(parent.getId(), viewer.seesBanned(), viewer.blockFilterId(), pageable);
        Map<Long, List<MentionResponse>> pageMentions = mentions.ofComments(page.getContent());
        return PageResponse.of(page, c -> toResponse(c, List.of(), viewer, pageMentions));
    }

    @Transactional
    public CommentResponse update(AuthenticatedUser principal, UUID commentId, CommentUpdateRequest req) {
        User me = currentUser.require(principal);
        Comment comment = requireVisible(commentId, visibility.viewerOf(me));
        if (comment.isDeleted()) {
            throw new ConflictException("comment-deleted", "Comentário removido não pode ser editado");
        }
        moderation.requireAuthor(me, comment.getAuthor(), "o comentário");
        comment.edit(req.text().strip(), clock.instant());
        return mapper.toResponse(comment, mentions.syncComment(comment));
    }

    /** Remoção feita por quem não é o autor (quem modera a festa ou ADMIN) entra na auditoria. */
    @Transactional
    public void delete(AuthenticatedUser principal, UUID commentId) {
        User me = currentUser.require(principal);
        Comment comment = requireVisible(commentId, visibility.viewerOf(me));
        if (comment.isDeleted()) {
            return; // idempotente
        }
        moderation.requireCanDeleteComment(me, comment);
        boolean byModerator = !moderation.isAuthor(me, comment.getAuthor());
        comment.softDelete(clock.instant(), byModerator);
        if (byModerator) {
            audit.record(me, ModerationActionType.COMMENT_REMOVED, AUDIT_TARGET, comment.getPublicId(), null);
        }
        takenDown(comment);
    }

    // ---- moderação por denúncias (uso interno do ReportService) ----

    /** Oculta até a decisão da moderação. Retorna false se o comentário já não estava no ar. */
    @Transactional
    public boolean hideByReports(UUID commentId) {
        return comments.findByPublicId(commentId).filter(c -> !c.isDeleted()).map(comment -> {
            comment.hideByReports(clock.instant());
            takenDown(comment);
            return true;
        }).orElse(false);
    }

    /** Remoção definitiva. Retorna false se o comentário não existe. */
    @Transactional
    public boolean removeByModeration(UUID commentId) {
        return comments.findByPublicId(commentId).map(comment -> {
            boolean wasVisible = !comment.isDeleted();
            comment.confirmRemoval(clock.instant());
            if (wasVisible) {
                takenDown(comment);
            }
            return true;
        }).orElse(false);
    }

    /** Devolve ao ar um comentário que estava oculto por denúncias julgadas improcedentes. */
    @Transactional
    public boolean restoreHidden(UUID commentId) {
        return comments.findByPublicId(commentId).filter(Comment::isHiddenByReports).map(comment -> {
            comment.restoreFromReports();
            adjustCounters(comment, 1);
            events.publishEvent(new DomainEvent.CommentRestored(comment.getAuthor().getId(),
                    comment.targetParty().getId(), comment.getId(), comment.getCreatedAt()));
            return true;
        }).orElse(false);
    }

    private void afterCreate(User me, Comment comment, @Nullable Comment parent, Party party) {
        if (parent != null) {
            comments.incrementReplies(parent.getId(), 1);
        }
        events.publishEvent(new DomainEvent.CommentCreated(me.getId(), party.getId(), comment.getId()));
    }

    private void takenDown(Comment comment) {
        adjustCounters(comment, -1);
        events.publishEvent(new DomainEvent.CommentRemoved(comment.getAuthor().getId(),
                comment.targetParty().getId(), comment.getId()));
    }

    private void adjustCounters(Comment comment, int delta) {
        if (comment.getParent() != null) {
            comments.incrementReplies(comment.getParent().getId(), delta);
        }
        if (comment.getPost() != null) {
            posts.incrementComments(comment.getPost().getId(), delta);
        }
    }

    /** O pai precisa existir, ser do mesmo alvo e ser de topo (respostas têm 1 nível só). */
    private @Nullable Comment resolveParent(@Nullable UUID parentId, @Nullable Party party, @Nullable Post post) {
        if (parentId == null) {
            return null;
        }
        Comment parent = comments.findByPublicId(parentId)
                .orElseThrow(() -> new NotFoundException("Comentário pai"));
        boolean sameTarget = party != null
                ? parent.getParty() != null && parent.getParty().getId().equals(party.getId())
                : post != null && parent.getPost() != null && parent.getPost().getId().equals(post.getId());
        if (!sameTarget) {
            throw new BusinessRuleException("parent-mismatch", "O comentário pai pertence a outro alvo");
        }
        if (parent.isReply()) {
            throw new BusinessRuleException("reply-depth", "Só é possível responder a comentários de topo (1 nível)");
        }
        if (parent.isDeleted()) {
            throw new BusinessRuleException("parent-deleted", "Não é possível responder a um comentário removido");
        }
        return parent;
    }

    /** Comentário de festa visível, em post que existe, de autor que quem vê pode enxergar (banimento). */
    private Comment requireVisible(UUID commentId, Viewer viewer) {
        Comment comment = comments.findByPublicId(commentId).orElseThrow(() -> new NotFoundException("Comentário"));
        Party party = comment.targetParty();
        boolean postGone = comment.getPost() != null && comment.getPost().isDeleted();
        if (!party.getStatus().isPublic() || postGone || !visibility.canSeeComment(comment, viewer)) {
            throw new NotFoundException("Comentário");
        }
        return comment;
    }

    private PageResponse<CommentResponse> withReplyPreview(Page<Comment> page, Viewer viewer) {
        List<Long> parentIds = page.getContent().stream()
                .filter(c -> c.getReplyCount() > 0)
                .map(Comment::getId)
                .toList();
        List<Comment> firstReplies = parentIds.isEmpty() ? List.of()
                : comments.findFirstRepliesOf(parentIds, viewer.seesBanned(), viewer.blockFilterId(), PREVIEW_REPLIES);
        List<Comment> all = new ArrayList<>(page.getContent());
        all.addAll(firstReplies);
        Map<Long, List<MentionResponse>> pageMentions = mentions.ofComments(all);
        Map<Long, List<CommentResponse>> preview = firstReplies.stream()
                .collect(Collectors.groupingBy(c -> c.getParent().getId(),
                        Collectors.mapping(c -> toResponse(c, List.of(), viewer, pageMentions), Collectors.toList())));
        return PageResponse.of(page,
                c -> toResponse(c, preview.getOrDefault(c.getId(), List.of()), viewer, pageMentions));
    }

    private CommentResponse toResponse(Comment c, List<CommentResponse> replies, Viewer viewer,
                                       Map<Long, List<MentionResponse>> pageMentions) {
        return mapper.toResponse(c, replies, visibility.isHiddenByBlock(c.getAuthor(), viewer),
                pageMentions.getOrDefault(c.getId(), List.of()));
    }

    private Viewer viewer(@Nullable AuthenticatedUser principal) {
        return visibility.viewerOf(currentUser.optional(principal).orElse(null));
    }
}
