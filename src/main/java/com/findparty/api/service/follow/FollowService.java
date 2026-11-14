package com.findparty.api.service.follow;

import java.util.List;
import java.util.Set;

import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.mapper.UserMapper;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.service.user.UserService;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Seguir/deixar de seguir (idempotentes) e listas de seguidores/seguindo. */
@Service
public class FollowService {

    private final FollowRepository follows;
    private final UserService userService;
    private final UserMapper userMapper;

    public FollowService(FollowRepository follows, UserService userService, UserMapper userMapper) {
        this.follows = follows;
        this.userService = userService;
        this.userMapper = userMapper;
    }

    @Transactional
    public void follow(User me, String username) {
        User target = userService.requireActiveByUsername(username);
        if (target.getId().equals(me.getId())) {
            throw new BadRequestException("cannot-follow-self", "Você não pode seguir a si mesmo");
        }
        follows.insertIfAbsent(me.getId(), target.getId());
    }

    @Transactional
    public void unfollow(User me, String username) {
        User target = userService.requireActiveByUsername(username);
        follows.deleteByPair(me.getId(), target.getId());
    }

    @Transactional(readOnly = true)
    public PageResponse<UserSummary> followers(String username, @Nullable User viewer, Pageable pageable) {
        User user = userService.requireActiveByUsername(username);
        return withFollowedByMe(follows.findFollowers(user.getId(), pageable), viewer);
    }

    @Transactional(readOnly = true)
    public PageResponse<UserSummary> following(String username, @Nullable User viewer, Pageable pageable) {
        User user = userService.requireActiveByUsername(username);
        return withFollowedByMe(follows.findFollowing(user.getId(), pageable), viewer);
    }

    /** Preenche followedByMe da página inteira com uma só consulta. */
    public PageResponse<UserSummary> withFollowedByMe(Page<User> page, @Nullable User viewer) {
        if (viewer == null || page.isEmpty()) {
            return PageResponse.of(page, u -> userMapper.toSummary(u));
        }
        List<Long> ids = page.getContent().stream().map(User::getId).toList();
        Set<Long> followed = follows.findFolloweeIdsAmong(viewer.getId(), ids);
        return PageResponse.of(page, u -> userMapper.toSummary(u, followed.contains(u.getId())));
    }
}
