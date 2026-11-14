package com.findparty.api.service.post;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.findparty.api.dto.request.media.PresignUploadRequest.UploadPurpose;
import com.findparty.api.dto.request.post.PostRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.post.PostResponse;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.PostMapper;
import com.findparty.api.model.party.Party;
import com.findparty.api.model.party.PartyStatus;
import com.findparty.api.model.post.Post;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.post.PostRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.ResourceAuthorization;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.media.MediaService;
import com.findparty.api.service.party.PartyLookup;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Posts de usuários sobre uma festa (texto + até 4 imagens). */
@Service
public class PostService {

    private final PostRepository posts;
    private final UserRepository users;
    private final PartyLookup lookup;
    private final ResourceAuthorization authz;
    private final MediaService media;
    private final PostMapper mapper;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public PostService(PostRepository posts, UserRepository users, PartyLookup lookup, ResourceAuthorization authz,
                       MediaService media, PostMapper mapper, ApplicationEventPublisher events, Clock clock) {
        this.posts = posts;
        this.users = users;
        this.lookup = lookup;
        this.authz = authz;
        this.media = media;
        this.mapper = mapper;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public PostResponse create(User me, UUID partyId, PostRequest req) {
        Party party = lookup.requirePublic(partyId);
        if (party.getStatus() == PartyStatus.CANCELADA) {
            throw new BusinessRuleException("party-cancelled", "Não é possível postar em festas canceladas");
        }
        List<String> keys = req.imageKeys() == null ? List.of() : req.imageKeys();
        media.requireOwnedKeys(me, UploadPurpose.POST_IMAGE, keys);
        Post post = posts.save(new Post(users.getReferenceById(me.getId()), party, req.text().strip(), keys));
        events.publishEvent(new DomainEvent.PostCreated(me.getId(), party.getId(), post.getId()));
        return mapper.toResponse(post);
    }

    @Transactional(readOnly = true)
    public PostResponse get(UUID postId) {
        return mapper.toResponse(require(postId));
    }

    @Transactional
    public PostResponse update(User me, UUID postId, PostRequest req) {
        Post post = require(postId);
        authz.requireAuthor(me, post.getAuthor().getId(), "o post");
        List<String> keys = req.imageKeys() == null ? List.of() : req.imageKeys();
        media.requireOwnedKeys(me, UploadPurpose.POST_IMAGE,
                keys.stream().filter(k -> !post.getImageKeys().contains(k)).toList());
        post.edit(req.text().strip(), keys, clock.instant());
        return mapper.toResponse(post);
    }

    @Transactional
    public void delete(User me, UUID postId) {
        Post post = require(postId);
        authz.requireCanDeletePost(me, post);
        post.softDelete(clock.instant());
        events.publishEvent(new DomainEvent.PostRemoved(post.getAuthor().getId(), post.getParty().getId(), post.getId()));
    }

    @Transactional(readOnly = true)
    public PageResponse<PostResponse> listForParty(UUID partyId, Pageable pageable) {
        Party party = lookup.requirePublic(partyId);
        return PageResponse.of(posts.findActiveByParty(party.getId(), unsorted(pageable)), mapper::toResponse);
    }

    @Transactional(readOnly = true)
    public PageResponse<PostResponse> listForUser(User author, Pageable pageable) {
        return PageResponse.of(posts.findActiveByAuthor(author.getId(), unsorted(pageable)), mapper::toResponse);
    }

    /** Usado pelo CommentService. */
    @Transactional(readOnly = true)
    public Post require(UUID postId) {
        Post post = posts.findActiveByPublicId(postId).orElseThrow(() -> new NotFoundException("Post"));
        if (!post.getParty().getStatus().isPublic()) {
            throw new NotFoundException("Post");
        }
        return post;
    }

    private static Pageable unsorted(Pageable p) {
        return PageRequest.of(p.getPageNumber(), p.getPageSize());
    }
}
