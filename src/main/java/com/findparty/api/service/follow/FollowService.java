package com.findparty.api.service.follow;

import java.util.List;
import java.util.Set;

import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.user.FollowResponse;
import com.findparty.api.dto.response.user.FollowStatus;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.UserMapper;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.follow.FollowRequestRepository;
import com.findparty.api.security.AccountStatePolicy;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.ContentVisibilityPolicy;
import com.findparty.api.service.event.DomainEvent;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.service.user.UserService;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seguir, deixar de seguir e listas de seguidores e seguindo.
 * <ul>
 *   <li><b>Conta aberta:</b> seguir é imediato.</li>
 *   <li><b>Conta privada:</b> seguir vira um pedido, que o dono aceita ou recusa
 *       ({@code GET /users/me/follow-requests}). Só quem foi aceito vê as listas do perfil e os posts.</li>
 *   <li>O dono da conta pode remover um seguidor a qualquer momento.</li>
 *   <li>Entre duas pessoas que se bloquearam, uma não existe para a outra (nos dois sentidos): seguir,
 *       aceitar ou recusar um pedido respondem 404, e quem bloqueou precisa desbloquear antes de seguir.
 *       Ver {@code BlockPolicy}.</li>
 * </ul>
 * PUT e DELETE são idempotentes.
 */
@Service
public class FollowService {

    private final FollowRepository follows;
    private final FollowRequestRepository requests;
    private final ContentVisibilityPolicy visibility;
    private final AccountStatePolicy accounts;
    private final UserService userService;
    private final CurrentUserService currentUser;
    private final UserMapper userMapper;
    private final ApplicationEventPublisher events;

    public FollowService(FollowRepository follows, FollowRequestRepository requests,
                         ContentVisibilityPolicy visibility, AccountStatePolicy accounts, UserService userService,
                         CurrentUserService currentUser, UserMapper userMapper, ApplicationEventPublisher events) {
        this.follows = follows;
        this.requests = requests;
        this.visibility = visibility;
        this.accounts = accounts;
        this.userService = userService;
        this.currentUser = currentUser;
        this.userMapper = userMapper;
        this.events = events;
    }

    /** {@code FOLLOWING} em conta aberta; {@code REQUESTED} em conta privada, até o dono aceitar. */
    @Transactional
    public FollowResponse follow(AuthenticatedUser principal, String username) {
        User me = currentUser.require(principal);
        User target = userService.requireVisibleByUsername(username, me);
        if (target.getId().equals(me.getId())) {
            throw new BadRequestException("cannot-follow-self", "Você não pode seguir a si mesmo");
        }
        if (follows.existsByFollowerIdAndFolloweeId(me.getId(), target.getId())) {
            return new FollowResponse(FollowStatus.FOLLOWING);
        }
        if (target.isPrivateAccount()) {
            if (requests.insertIfAbsent(me.getId(), target.getId()) == 1) {
                events.publishEvent(new DomainEvent.FollowRequested(me.getId(), target.getId()));
            }
            return new FollowResponse(FollowStatus.REQUESTED);
        }
        if (follows.insertIfAbsent(me.getId(), target.getId()) == 1) {
            events.publishEvent(new DomainEvent.UserFollowed(me.getId(), target.getId()));
        }
        return new FollowResponse(FollowStatus.FOLLOWING);
    }

    /** Deixa de seguir; também cancela um pedido pendente. */
    @Transactional
    public void unfollow(AuthenticatedUser principal, String username) {
        User me = currentUser.require(principal);
        User target = userService.requireVisibleByUsername(username, me);
        follows.deleteByPair(me.getId(), target.getId());
        requests.deleteByPair(me.getId(), target.getId());
    }

    /** Pedidos recebidos, mais antigos primeiro. */
    @Transactional(readOnly = true)
    public PageResponse<UserSummary> incomingRequests(AuthenticatedUser principal, Pageable pageable) {
        User me = currentUser.require(principal);
        return PageResponse.of(requests.findIncoming(me.getId(), pageable), u -> userMapper.toSummary(u));
    }

    /** Aceita o pedido. As duas contas precisam estar ativas no momento da aprovação. */
    @Transactional
    public void acceptRequest(AuthenticatedUser principal, String username) {
        User me = currentUser.require(principal);
        User requester = userService.requireVisibleByUsername(username, me);
        if (!requests.existsByRequesterIdAndTargetId(requester.getId(), me.getId())) {
            throw new NotFoundException("Pedido para seguir");
        }
        accounts.requireAllActive(requester, me);
        requests.deleteByPair(requester.getId(), me.getId());
        if (follows.insertIfAbsent(requester.getId(), me.getId()) == 1) {
            events.publishEvent(new DomainEvent.FollowRequestAccepted(me.getId(), requester.getId()));
        }
    }

    /** Recusa o pedido (idempotente). Quem pediu não é avisado. */
    @Transactional
    public void rejectRequest(AuthenticatedUser principal, String username) {
        User me = currentUser.require(principal);
        User requester = userService.requireVisibleByUsername(username, me);
        requests.deleteByPair(requester.getId(), me.getId());
    }

    /** Remove um seguidor (idempotente). Numa conta privada, ele precisa pedir de novo para voltar. */
    @Transactional
    public void removeFollower(AuthenticatedUser principal, String username) {
        User me = currentUser.require(principal);
        User follower = userService.requireVisibleByUsername(username, me);
        follows.deleteByPair(follower.getId(), me.getId());
    }

    @Transactional(readOnly = true)
    public PageResponse<UserSummary> followers(String username, @Nullable AuthenticatedUser viewerPrincipal,
                                               Pageable pageable) {
        User viewer = currentUser.optional(viewerPrincipal).orElse(null);
        User user = userService.requireVisibleByUsername(username, viewer);
        visibility.requireCanSeeProfileLists(user, viewer);
        return withFollowedByMe(follows.findFollowers(user.getId(), visibility.viewerOf(viewer).blockFilterId(),
                pageable), viewer);
    }

    @Transactional(readOnly = true)
    public PageResponse<UserSummary> following(String username, @Nullable AuthenticatedUser viewerPrincipal,
                                               Pageable pageable) {
        User viewer = currentUser.optional(viewerPrincipal).orElse(null);
        User user = userService.requireVisibleByUsername(username, viewer);
        visibility.requireCanSeeProfileLists(user, viewer);
        return withFollowedByMe(follows.findFollowing(user.getId(), visibility.viewerOf(viewer).blockFilterId(),
                pageable), viewer);
    }

    /** Preenche followedByMe da página inteira com uma só consulta. Uso interno de outros services. */
    public PageResponse<UserSummary> withFollowedByMe(Page<User> page, @Nullable User viewer) {
        if (viewer == null || page.isEmpty()) {
            return PageResponse.of(page, u -> userMapper.toSummary(u));
        }
        List<Long> ids = page.getContent().stream().map(User::getId).toList();
        Set<Long> followed = follows.findFolloweeIdsAmong(viewer.getId(), ids);
        return PageResponse.of(page, u -> userMapper.toSummary(u, followed.contains(u.getId())));
    }
}
