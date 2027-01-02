package com.findparty.api.controller.comment;

import java.util.UUID;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.comment.CommentRequest;
import com.findparty.api.dto.request.comment.CommentUpdateRequest;
import com.findparty.api.dto.request.common.PageQuery;
import com.findparty.api.dto.response.comment.CommentResponse;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.comment.CommentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Comentários")
public class CommentController {

    private final CommentService commentService;

    public CommentController(CommentService commentService) {
        this.commentService = commentService;
    }

    @GetMapping("/parties/{id}/comments")
    @Operation(summary = "Comentários de topo da festa (com prévia das respostas)")
    public PageResponse<CommentResponse> listForParty(@PathVariable UUID id, @CurrentUser @Nullable AuthenticatedUser me,
                                                      @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return commentService.listForParty(id, me, page.toPageable());
    }

    @PostMapping("/parties/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Comenta na festa (parentId = responder a um comentário de topo)")
    public CommentResponse commentOnParty(@PathVariable UUID id, @CurrentUser AuthenticatedUser me,
                                          @Valid @RequestBody CommentRequest request) {
        return commentService.commentOnParty(me, id, request);
    }

    @GetMapping("/posts/{postId}/comments")
    @Operation(summary = "Comentários de topo do post")
    public PageResponse<CommentResponse> listForPost(@PathVariable UUID postId, @CurrentUser @Nullable AuthenticatedUser me,
                                                     @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return commentService.listForPost(postId, me, page.toPageable());
    }

    @PostMapping("/posts/{postId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Comenta no post")
    public CommentResponse commentOnPost(@PathVariable UUID postId, @CurrentUser AuthenticatedUser me,
                                         @Valid @RequestBody CommentRequest request) {
        return commentService.commentOnPost(me, postId, request);
    }

    @GetMapping("/comments/{commentId}")
    @Operation(summary = "Um comentário, com a prévia das respostas e a festa ou o post a que pertence")
    public CommentResponse get(@PathVariable UUID commentId, @CurrentUser @Nullable AuthenticatedUser me) {
        return commentService.get(commentId, me);
    }

    @GetMapping("/comments/{commentId}/replies")
    @Operation(summary = "Respostas de um comentário")
    public PageResponse<CommentResponse> replies(@PathVariable UUID commentId, @CurrentUser @Nullable AuthenticatedUser me,
                                                 @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return commentService.replies(commentId, me, page.toPageable());
    }

    @PatchMapping("/comments/{commentId}")
    @Operation(summary = "Edita o comentário (autor)")
    public CommentResponse update(@PathVariable UUID commentId, @CurrentUser AuthenticatedUser me,
                                  @Valid @RequestBody CommentUpdateRequest request) {
        return commentService.update(me, commentId, request);
    }

    @DeleteMapping("/comments/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove o comentário (autor, organizador da festa ou ADMIN)")
    public void delete(@PathVariable UUID commentId, @CurrentUser AuthenticatedUser me) {
        commentService.delete(me, commentId);
    }
}
