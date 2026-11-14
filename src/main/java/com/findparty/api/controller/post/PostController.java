package com.findparty.api.controller.post;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;

import com.findparty.api.config.WebConfig;
import com.findparty.api.dto.request.post.PostRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.post.PostResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.post.PostService;
import com.findparty.api.service.user.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Posts")
public class PostController {

    private final PostService postService;
    private final CurrentUserService currentUser;

    public PostController(PostService postService, CurrentUserService currentUser) {
        this.postService = postService;
        this.currentUser = currentUser;
    }

    @GetMapping("/parties/{id}/posts")
    @Operation(summary = "Posts sobre a festa")
    public PageResponse<PostResponse> list(@PathVariable UUID id,
                                           @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return postService.listForParty(id, pageable);
    }

    @PostMapping("/parties/{id}/posts")
    @Operation(summary = "Publica um post sobre a festa")
    public ResponseEntity<PostResponse> create(@PathVariable UUID id, @CurrentUser AuthenticatedUser me,
                                               @Valid @RequestBody PostRequest request) {
        PostResponse created = postService.create(currentUser.require(me), id, request);
        return ResponseEntity.created(URI.create(WebConfig.API_PREFIX + "/posts/" + created.id())).body(created);
    }

    @GetMapping("/posts/{postId}")
    @Operation(summary = "Detalhe do post")
    public PostResponse get(@PathVariable UUID postId) {
        return postService.get(postId);
    }

    @PatchMapping("/posts/{postId}")
    @Operation(summary = "Edita o post (autor)")
    public PostResponse update(@PathVariable UUID postId, @CurrentUser AuthenticatedUser me,
                               @Valid @RequestBody PostRequest request) {
        return postService.update(currentUser.require(me), postId, request);
    }

    @DeleteMapping("/posts/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove o post (autor, organizador da festa ou ADMIN)")
    public void delete(@PathVariable UUID postId, @CurrentUser AuthenticatedUser me) {
        postService.delete(currentUser.require(me), postId);
    }
}
