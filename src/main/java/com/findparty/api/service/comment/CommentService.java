package com.findparty.api.service.comment;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.findparty.api.dto.request.comment.CommentRequest;
import com.findparty.api.dto.request.comment.CommentUpdateRequest;
import com.findparty.api.dto.response.comment.CommentResponse;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.CommentMapper;
import com.findparty.api.model.comment.Comment;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.comment.CommentRepository;
import com.findparty.api.repository.post.PostRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.ResourceAuthorization;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.service.post.PostService;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Comentários em festas e em posts, com respostas de 1 nível. Edição pelo autor; remoção (soft) pelo autor,
 * pelo organizador da festa ou por ADMIN.
 */
@Service
public class CommentService {

    static final int PREVIEW_REPLIES = 2;

    private final CommentRepository comments;
    private final PostRepository posts;
    private final UserRepository users;
    private final PartyLookup lookup;
    private final PostService postService;
    private final ResourceAuthorization authz;
    private final CommentMapper mapper;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public CommentService(CommentRepository comments, PostRepository posts, UserRepository users, PartyLookup lookup,
                          PostService postService, ResourceAuthorization authz, CommentMapper mapper,
                          ApplicationEventPublisher events, Clock clock) {
        this.comments = comments;
        this.posts = posts;
        this.users = users;
        this.lookup = lookup;
        this.postService = postService;
        this.authz = authz;
        this.mapper = mapper;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public CommentResponse commentOnParty(User me, UUID partyId, CommentRequest req) {
        Party party = lookup.requirePublic(partyId);
        Comment parent = resolveParent(req.parentId(), party, null);
        Comment comment = comments.save(Comment.onParty(users.getReferenceById(me.getId()), party, parent,
                req.text().strip()));
        afterCreate(me, comment, parent, party);
        return mapper.toResponse(comment);
    }

    @Transactional
    public CommentResponse commentOnPost(User me, UUID postId, CommentRequest req) {
        Post post = postService.require(postId);
        Comment parent = resolveParent(req.parentId(), null, post);
        Comment comment = comments.save(Comment.onPost(users.getReferenceById(me.getId()), post, parent,
                req.text().strip()));
        posts.incrementComments(post.getId(), 1);
        afterCreate(me, comment, parent, post.getParty());
        return mapper.toResponse(comment);
    }

    @Transactional(readOnly = true)
    public PageResponse<CommentResponse> listForParty(UUID partyId, Pageable pageable) {
        Party party = lookup.requirePublic(partyId);
        return withReplyPreview(comments.findTopLevelByParty(party.getId(), unsorted(pageable)));
    }

    @Transactional(readOnly = true)
    public PageResponse<CommentResponse> listForPost(UUID postId, Pageable pageable) {
        Post post = postService.require(postId);
        return withReplyPreview(comments.findTopLevelByPost(post.getId(), unsorted(pageable)));
    }

    @Transactional(readOnly = true)
    public PageResponse<CommentResponse> replies(UUID commentId, Pageable pageable) {
        Comment parent = requireVisible(commentId);
        return PageResponse.of(comments.findReplies(parent.getId(), unsorted(pageable)), c -> mapper.toResponse(c));
    }

    @Transactional
    public CommentResponse update(User me, UUID commentId, CommentUpdateRequest req) {
        Comment comment = requireVisible(commentId);
        if (comment.isDeleted()) {
            throw new ConflictException("comment-deleted", "Comentário removido não pode ser editado");
        }
        authz.requireAuthor(me, comment.getAuthor().getId(), "o comentário");
        comment.edit(req.text().strip(), clock.instant());
        return mapper.toResponse(comment);
    }

    @Transactional
    public void delete(User me, UUID commentId) {
        Comment comment = requireVisible(commentId);
        if (comment.isDeleted()) {
            return; // idempotente
        }
        if (!authz.canDeleteComment(me, comment)) {
            throw new ForbiddenActionException("Você não pode remover este comentário");
        }
        boolean byModerator = !comment.getAuthor().getId().equals(me.getId());
        comment.softDelete(clock.instant(), byModerator);
        events.publishEvent(new DomainEvent.CommentRemoved(comment.getAuthor().getId(),
                comment.targetParty().getId(), comment.getId()));
    }

    private void afterCreate(User me, Comment comment, @Nullable Comment parent, Party party) {
        if (parent != null) {
            comments.incrementReplies(parent.getId(), 1);
        }
        events.publishEvent(new DomainEvent.CommentCreated(me.getId(), party.getId(), comment.getId()));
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

    private Comment requireVisible(UUID commentId) {
        Comment comment = comments.findByPublicId(commentId).orElseThrow(() -> new NotFoundException("Comentário"));
        Party party = comment.targetParty();
        if (!party.getStatus().isPublic() || (comment.getPost() != null && comment.getPost().isDeleted())) {
            throw new NotFoundException("Comentário");
        }
        return comment;
    }

    private PageResponse<CommentResponse> withReplyPreview(Page<Comment> page) {
        List<Long> parentIds = page.getContent().stream()
                .filter(c -> c.getReplyCount() > 0)
                .map(Comment::getId)
                .toList();
        Map<Long, List<CommentResponse>> preview = parentIds.isEmpty() ? Map.of()
                : comments.findFirstRepliesOf(parentIds, PREVIEW_REPLIES).stream()
                        .collect(Collectors.groupingBy(c -> c.getParent().getId(),
                                Collectors.mapping(c -> mapper.toResponse(c), Collectors.toList())));
        return PageResponse.of(page, c -> mapper.toResponse(c, preview.getOrDefault(c.getId(), List.of())));
    }

    private static Pageable unsorted(Pageable p) {
        return PageRequest.of(p.getPageNumber(), p.getPageSize());
    }
}
