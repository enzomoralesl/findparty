package com.findparty.api.controller.follow;

import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.follow.FollowService;
import com.findparty.api.service.user.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/users/{username}")
@Tag(name = "Seguir")
public class FollowController {

    private final FollowService followService;
    private final CurrentUserService currentUser;

    public FollowController(FollowService followService, CurrentUserService currentUser) {
        this.followService = followService;
        this.currentUser = currentUser;
    }

    @PutMapping("/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Seguir (idempotente)")
    public void follow(@PathVariable String username, @CurrentUser AuthenticatedUser me) {
        followService.follow(currentUser.require(me), username);
    }

    @DeleteMapping("/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Deixar de seguir (idempotente)")
    public void unfollow(@PathVariable String username, @CurrentUser AuthenticatedUser me) {
        followService.unfollow(currentUser.require(me), username);
    }

    @GetMapping("/followers")
    @Operation(summary = "Seguidores")
    public PageResponse<UserSummary> followers(@PathVariable String username,
                                               @CurrentUser @Nullable AuthenticatedUser me,
                                               @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return followService.followers(username, currentUser.optional(me).orElse(null), pageable);
    }

    @GetMapping("/following")
    @Operation(summary = "Quem o usuário segue")
    public PageResponse<UserSummary> following(@PathVariable String username,
                                               @CurrentUser @Nullable AuthenticatedUser me,
                                               @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return followService.following(username, currentUser.optional(me).orElse(null), pageable);
    }
}
