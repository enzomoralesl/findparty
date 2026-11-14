package com.findparty.api.controller.user;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.user.ChangePasswordRequest;
import com.findparty.api.dto.request.user.DeleteAccountRequest;
import com.findparty.api.dto.request.user.UpdateProfileRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.post.PostResponse;
import com.findparty.api.dto.response.rating.RatingResponse;
import com.findparty.api.dto.response.user.PublicProfileResponse;
import com.findparty.api.dto.response.user.UserProfileResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.post.PostService;
import com.findparty.api.service.rating.RatingService;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.service.user.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/users")
@Tag(name = "Usuários")
public class UserController {

    private final UserService userService;
    private final RatingService ratingService;
    private final PostService postService;
    private final CurrentUserService currentUser;

    public UserController(UserService userService, RatingService ratingService, PostService postService,
                          CurrentUserService currentUser) {
        this.userService = userService;
        this.ratingService = ratingService;
        this.postService = postService;
        this.currentUser = currentUser;
    }

    @GetMapping("/me")
    @Operation(summary = "Meu perfil (com e-mail e papel)")
    public UserProfileResponse me(@CurrentUser AuthenticatedUser me) {
        return userService.me(currentUser.require(me));
    }

    @PatchMapping("/me")
    @Operation(summary = "Atualiza meu perfil (campos nulos são ignorados)")
    public UserProfileResponse updateMe(@CurrentUser AuthenticatedUser me, @Valid @RequestBody UpdateProfileRequest request) {
        return userService.updateMe(currentUser.require(me), request);
    }

    @PutMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Troca a senha e encerra as outras sessões")
    public void changePassword(@CurrentUser AuthenticatedUser me, @Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(currentUser.require(me), request);
    }

    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Exclui minha conta (soft delete + anonimização); exige a senha")
    public void deleteMe(@CurrentUser AuthenticatedUser me, @Valid @RequestBody DeleteAccountRequest request) {
        userService.deleteMe(currentUser.require(me), request);
    }

    @GetMapping("/{username}")
    @Operation(summary = "Perfil público com contadores")
    public PublicProfileResponse profile(@PathVariable String username, @CurrentUser @Nullable AuthenticatedUser me) {
        return userService.publicProfile(username, currentUser.optional(me).orElse(null));
    }

    @GetMapping("/{username}/ratings")
    @Operation(summary = "Avaliações feitas pelo usuário")
    public PageResponse<RatingResponse> ratings(@PathVariable String username,
                                                @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ratingService.listForUser(userService.requireActiveByUsername(username), pageable);
    }

    @GetMapping("/{username}/posts")
    @Operation(summary = "Posts do usuário")
    public PageResponse<PostResponse> posts(@PathVariable String username,
                                            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return postService.listForUser(userService.requireActiveByUsername(username), pageable);
    }
}
