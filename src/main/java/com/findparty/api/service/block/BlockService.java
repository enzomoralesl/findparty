package com.findparty.api.service.block;

import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.mapper.UserMapper;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.follow.FollowRequestRepository;
import com.findparty.api.repository.user.UserBlockRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.BlockPolicy;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.service.user.UserService;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bloquear e desbloquear. Só usuários comuns se bloqueiam ({@link BlockPolicy#requireCanBlock}). O que o
 * bloqueio impede e como o conteúdo aparece estão na {@link BlockPolicy} e na {@code ContentVisibilityPolicy};
 * aqui só se grava o bloqueio e se desfazem os follows e os pedidos para seguir, nos dois sentidos.
 */
@Service
public class BlockService {

    private final UserBlockRepository blocks;
    private final BlockPolicy blockPolicy;
    private final FollowRepository follows;
    private final FollowRequestRepository followRequests;
    private final UserService userService;
    private final CurrentUserService currentUser;
    private final UserMapper mapper;

    public BlockService(UserBlockRepository blocks, BlockPolicy blockPolicy, FollowRepository follows,
                        FollowRequestRepository followRequests, UserService userService,
                        CurrentUserService currentUser, UserMapper mapper) {
        this.blocks = blocks;
        this.blockPolicy = blockPolicy;
        this.follows = follows;
        this.followRequests = followRequests;
        this.userService = userService;
        this.currentUser = currentUser;
        this.mapper = mapper;
    }

    @Transactional
    public void block(AuthenticatedUser principal, String username) {
        User me = currentUser.require(principal);
        User target = userService.requireExistingByUsername(username, me);
        if (target.getId().equals(me.getId())) {
            throw new BadRequestException("cannot-block-self", "Você não pode bloquear a si mesmo");
        }
        blockPolicy.requireCanBlock(me, target);
        if (blocks.insertIfAbsent(me.getId(), target.getId()) == 1) {
            follows.deleteByPair(me.getId(), target.getId());
            follows.deleteByPair(target.getId(), me.getId());
            followRequests.deleteBetween(me.getId(), target.getId());
        }
    }

    @Transactional
    public void unblock(AuthenticatedUser principal, String username) {
        User me = currentUser.require(principal);
        User target = userService.requireExistingByUsername(username, me);
        blocks.deleteByPair(me.getId(), target.getId());
    }

    @Transactional(readOnly = true)
    public PageResponse<UserSummary> blocked(AuthenticatedUser principal, Pageable pageable) {
        User me = currentUser.require(principal);
        return PageResponse.of(blocks.findBlocked(me.getId(), pageable), mapper::toSummary);
    }
}
