package com.findparty.api.controller.follow;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.common.PageQuery;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.user.FollowResponse;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.block.BlockService;
import com.findparty.api.service.follow.FollowService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Relações entre usuários: seguir e bloquear. PUT/DELETE idempotentes. */
@RestController
@RequestMapping("/users/{username}")
@Tag(name = "Seguir e bloquear")
public class FollowController {

    private final FollowService followService;
    private final BlockService blockService;

    public FollowController(FollowService followService, BlockService blockService) {
        this.followService = followService;
        this.blockService = blockService;
    }

    @PutMapping("/follow")
    @Operation(summary = "Seguir: FOLLOWING em conta aberta; REQUESTED em conta privada, até o dono aceitar")
    public FollowResponse follow(@PathVariable String username, @CurrentUser AuthenticatedUser me) {
        return followService.follow(me, username);
    }

    @DeleteMapping("/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Deixar de seguir (também cancela um pedido pendente)")
    public void unfollow(@PathVariable String username, @CurrentUser AuthenticatedUser me) {
        followService.unfollow(me, username);
    }

    @GetMapping("/followers")
    @Operation(summary = "Seguidores (conta privada: só para seguidores aprovados)")
    public PageResponse<UserSummary> followers(@PathVariable String username,
                                               @CurrentUser @Nullable AuthenticatedUser me,
                                               @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return followService.followers(username, me, page.toPageable());
    }

    @GetMapping("/following")
    @Operation(summary = "Quem o usuário segue (conta privada: só para seguidores aprovados)")
    public PageResponse<UserSummary> following(@PathVariable String username,
                                               @CurrentUser @Nullable AuthenticatedUser me,
                                               @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return followService.following(username, me, page.toPageable());
    }

    @PutMapping("/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Bloquear (os dois deixam de se seguir)")
    public void block(@PathVariable String username, @CurrentUser AuthenticatedUser me) {
        blockService.block(me, username);
    }

    @DeleteMapping("/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Desbloquear")
    public void unblock(@PathVariable String username, @CurrentUser AuthenticatedUser me) {
        blockService.unblock(me, username);
    }
}
