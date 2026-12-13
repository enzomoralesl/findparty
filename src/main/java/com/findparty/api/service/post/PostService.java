package com.findparty.api.service.post;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.findparty.api.dto.request.media.PresignUploadRequest.UploadPurpose;
import com.findparty.api.dto.request.post.PostRequest;
import com.findparty.api.dto.response.common.MentionResponse;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.post.PostResponse;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.PostMapper;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.post.PostRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.BlockPolicy;
import com.findparty.api.security.ContentModerationPolicy;
import com.findparty.api.security.ContentVisibilityPolicy;
import com.findparty.api.security.ContentVisibilityPolicy.Viewer;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.media.MediaService;
import com.findparty.api.service.mention.MentionService;
import com.findparty.api.service.party.PartyLookup;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.service.user.EmailVerificationPolicy;
import com.findparty.api.service.user.UserService;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Posts de usuários sobre uma festa (texto + até 4 imagens). Quem publica, vê, edita e remove é decidido
 * pelas políticas de {@code security/}: {@link BlockPolicy}, {@link ContentVisibilityPolicy} (contas banidas,
 * contas privadas e bloqueio) e {@link ContentModerationPolicy}.
 */
@Service
public class PostService {

    static final String AUDIT_TARGET = "POST";

    private final PostRepository posts;
    private final PartyLookup lookup;
    private final BlockPolicy blocks;
    private final ContentVisibilityPolicy visibility;
    private final ContentModerationPolicy moderation;
    private final CurrentUserService currentUser;
    private final EmailVerificationPolicy emailPolicy;
    private final UserService userService;
    private final MediaService media;
    private final AuditService audit;
    private final PostMapper mapper;
    private final MentionService mentions;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public PostService(PostRepository posts, PartyLookup lookup, BlockPolicy blocks,
                       ContentVisibilityPolicy visibility, ContentModerationPolicy moderation,
                       CurrentUserService currentUser, EmailVerificationPolicy emailPolicy, UserService userService,
                       MediaService media, AuditService audit, PostMapper mapper, MentionService mentions,
                       ApplicationEventPublisher events, Clock clock) {
        this.posts = posts;
        this.lookup = lookup;
        this.blocks = blocks;
        this.visibility = visibility;
        this.moderation = moderation;
        this.currentUser = currentUser;
        this.emailPolicy = emailPolicy;
        this.userService = userService;
        this.media = media;
        this.audit = audit;
        this.mapper = mapper;
        this.mentions = mentions;
        this.events = events;
        this.clock = clock;
    }

    /** Quem foi bloqueado pelo organizador não publica posts nas festas dele. */
    @Transactional
    public PostResponse create(AuthenticatedUser principal, UUID partyId, PostRequest req) {
        User me = currentUser.require(principal);
        emailPolicy.requireVerified(me);
        Party party = lookup.requirePublic(partyId);
        if (party.getStatus() == PartyStatus.CANCELADA) {
            throw new BusinessRuleException("party-cancelled", "Não é possível postar em festas canceladas");
        }
        blocks.requireNotBlockedBy(me, party.getOrganizer());
        List<String> keys = req.imageKeys() == null ? List.of() : req.imageKeys();
        media.requireOwnedKeys(me, UploadPurpose.POST_IMAGE, keys);
        Post post = posts.save(new Post(me, party, req.text().strip(), keys));
        events.publishEvent(new DomainEvent.PostCreated(me.getId(), party.getId(), post.getId()));
        return mapper.toResponse(post, mentions.syncPost(post));
    }

    @Transactional(readOnly = true)
    public PostResponse get(UUID postId, @Nullable AuthenticatedUser viewerPrincipal) {
        Viewer viewer = viewer(viewerPrincipal);
        Post post = requireVisible(postId, viewer);
        return mapper.toResponse(post, visibility.isHiddenByBlock(post.getAuthor(), viewer), mentions.ofPost(post));
    }

    @Transactional
    public PostResponse update(AuthenticatedUser principal, UUID postId, PostRequest req) {
        User me = currentUser.require(principal);
        Post post = requireVisible(postId, me);
        moderation.requireAuthor(me, post.getAuthor(), "o post");
        List<String> keys = req.imageKeys() == null ? List.of() : req.imageKeys();
        media.requireOwnedKeys(me, UploadPurpose.POST_IMAGE,
                keys.stream().filter(k -> !post.getImageKeys().contains(k)).toList());
        post.edit(req.text().strip(), keys, clock.instant());
        return mapper.toResponse(post, mentions.syncPost(post));
    }

    /** Autor, quem modera a festa ou ADMIN. Remoção feita por quem não é o autor entra na auditoria. */
    @Transactional
    public void delete(AuthenticatedUser principal, UUID postId) {
        User me = currentUser.require(principal);
        Post post = requireVisible(postId, me);
        moderation.requireCanDeletePost(me, post);
        post.softDelete(clock.instant());
        if (!moderation.isAuthor(me, post.getAuthor())) {
            audit.record(me, ModerationActionType.POST_REMOVED, AUDIT_TARGET, post.getPublicId(), null);
        }
        publishRemoved(post);
    }

    @Transactional(readOnly = true)
    public PageResponse<PostResponse> listForParty(UUID partyId, @Nullable AuthenticatedUser viewerPrincipal,
                                                   Pageable pageable) {
        Party party = lookup.requirePublic(partyId);
        Viewer viewer = viewer(viewerPrincipal);
        Page<Post> page = posts.findActiveByParty(party.getId(), viewer.id(), viewer.seesBanned(),
                visibility.seesPrivatePostsOf(party, viewer), viewer.blockFilterId(), pageable);
        Map<Long, List<MentionResponse>> pageMentions = mentions.ofPosts(page.getContent());
        return PageResponse.of(page, p -> mapper.toResponse(p, visibility.isHiddenByBlock(p.getAuthor(), viewer),
                pageMentions.getOrDefault(p.getId(), List.of())));
    }

    /** Posts de um usuário. Em conta privada, só para os seguidores aprovados. */
    @Transactional(readOnly = true)
    public PageResponse<PostResponse> listForUsername(String username, @Nullable AuthenticatedUser viewerPrincipal,
                                                      Pageable pageable) {
        Viewer viewer = viewer(viewerPrincipal);
        User author = userService.requireVisibleByUsername(username, viewer.user());
        visibility.requireCanSeeProfileLists(author, viewer.user());
        boolean hiddenByBlock = visibility.isHiddenByBlock(author, viewer);
        Page<Post> page = posts.findActiveByAuthor(author.getId(), pageable);
        Map<Long, List<MentionResponse>> pageMentions = mentions.ofPosts(page.getContent());
        return PageResponse.of(page, p -> mapper.toResponse(p, hiddenByBlock,
                pageMentions.getOrDefault(p.getId(), List.of())));
    }

    /** Uso interno: post ativo, de festa visível, que {@code viewer} pode ver; senão 404. */
    @Transactional(readOnly = true)
    public Post requireVisible(UUID postId, @Nullable User viewer) {
        return requireVisible(postId, visibility.viewerOf(viewer));
    }

    private Post requireVisible(UUID postId, Viewer viewer) {
        Post post = posts.findActiveByPublicId(postId).orElseThrow(() -> new NotFoundException("Post"));
        if (!post.getParty().getStatus().isPublic() || !visibility.canSeePost(post, viewer)) {
            throw new NotFoundException("Post");
        }
        return post;
    }

    // ---- moderação por denúncias (uso interno do ReportService) ----

    /** Oculta até a decisão da moderação. Retorna false se o post já não estava no ar. */
    @Transactional
    public boolean hideByReports(UUID postId) {
        return posts.findActiveByPublicId(postId).map(post -> {
            post.hideByReports(clock.instant());
            publishRemoved(post);
            return true;
        }).orElse(false);
    }

    /** Remoção definitiva. Retorna false se o post não existe. */
    @Transactional
    public boolean removeByModeration(UUID postId) {
        return posts.findByPublicId(postId).map(post -> {
            boolean wasVisible = !post.isDeleted();
            post.confirmRemoval(clock.instant());
            if (wasVisible) {
                publishRemoved(post);
            }
            return true;
        }).orElse(false);
    }

    /** Devolve ao ar um post que estava oculto por denúncias julgadas improcedentes. */
    @Transactional
    public boolean restoreHidden(UUID postId) {
        return posts.findByPublicId(postId).filter(Post::isHiddenByReports).map(post -> {
            post.restoreFromReports();
            events.publishEvent(new DomainEvent.PostRestored(post.getAuthor().getId(), post.getParty().getId(),
                    post.getId(), post.getCreatedAt()));
            return true;
        }).orElse(false);
    }

    private void publishRemoved(Post post) {
        events.publishEvent(new DomainEvent.PostRemoved(post.getAuthor().getId(), post.getParty().getId(), post.getId()));
    }

    private Viewer viewer(@Nullable AuthenticatedUser principal) {
        return visibility.viewerOf(currentUser.optional(principal).orElse(null));
    }
}
