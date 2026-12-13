package com.findparty.api.controller.admin;

import java.util.UUID;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.admin.DecisionNoteRequest;
import com.findparty.api.dto.request.admin.RoleChangeRequest;
import com.findparty.api.dto.request.admin.UserStatusRequest;
import com.findparty.api.dto.request.common.PageQuery;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.user.AdminUserResponse;
import com.findparty.api.dto.response.user.OrganizerRequestResponse;
import com.findparty.api.model.user.OrganizerRequestStatus;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.rating.RatingService;
import com.findparty.api.service.user.OrganizerRequestService;
import com.findparty.api.service.user.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Moderação: usuários, solicitações de organizador e avaliações. */
@RestController
@RequestMapping("/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin")
public class AdminUserController {

    private final UserService userService;
    private final OrganizerRequestService organizerRequests;
    private final RatingService ratingService;

    public AdminUserController(UserService userService, OrganizerRequestService organizerRequests,
                               RatingService ratingService) {
        this.userService = userService;
        this.organizerRequests = organizerRequests;
        this.ratingService = ratingService;
    }

    @GetMapping("/users")
    @Operation(summary = "Busca usuários por username, e-mail ou nome (mais recentes primeiro)")
    public PageResponse<AdminUserResponse> users(@RequestParam(required = false) @Nullable String q,
                                                 @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return userService.adminSearch(q, page.toPageable());
    }

    @PatchMapping("/users/{userId}/role")
    @Operation(summary = "Altera o papel do usuário")
    public AdminUserResponse changeRole(@PathVariable Long userId, @CurrentUser AuthenticatedUser me,
                                        @Valid @RequestBody RoleChangeRequest request) {
        return userService.changeRole(me, userId, request);
    }

    @PatchMapping("/users/{userId}/status")
    @Operation(summary = "Ativa ou bane o usuário (banir cancela as festas futuras dele)")
    public AdminUserResponse setStatus(@PathVariable Long userId, @CurrentUser AuthenticatedUser me,
                                       @Valid @RequestBody UserStatusRequest request) {
        return userService.setEnabled(me, userId, request.enabled());
    }

    @DeleteMapping("/users/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove o usuário (soft delete + anonimização; cancela as festas futuras dele)")
    public void deleteUser(@PathVariable Long userId, @CurrentUser AuthenticatedUser me) {
        userService.adminDelete(me, userId);
    }

    @GetMapping("/organizer-requests")
    @Operation(summary = "Solicitações de organizador por status (padrão PENDING), mais antigas primeiro")
    public PageResponse<OrganizerRequestResponse> organizerRequests(
            @RequestParam(defaultValue = "PENDING") OrganizerRequestStatus status,
            @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return organizerRequests.list(status, page.toPageable());
    }

    @PostMapping("/organizer-requests/{requestId}/approve")
    @Operation(summary = "Aprova a solicitação (usuário vira ORGANIZER)")
    public OrganizerRequestResponse approve(@PathVariable Long requestId, @CurrentUser AuthenticatedUser me,
                                            @Valid @RequestBody(required = false) @Nullable DecisionNoteRequest decision) {
        return organizerRequests.decide(me, requestId, true, orEmpty(decision));
    }

    @PostMapping("/organizer-requests/{requestId}/reject")
    @Operation(summary = "Rejeita a solicitação")
    public OrganizerRequestResponse reject(@PathVariable Long requestId, @CurrentUser AuthenticatedUser me,
                                           @Valid @RequestBody(required = false) @Nullable DecisionNoteRequest decision) {
        return organizerRequests.decide(me, requestId, false, orEmpty(decision));
    }

    @DeleteMapping("/ratings/{ratingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove uma avaliação (moderação)")
    public void deleteRating(@PathVariable UUID ratingId, @CurrentUser AuthenticatedUser me) {
        ratingService.adminDelete(me, ratingId);
    }

    private static DecisionNoteRequest orEmpty(@Nullable DecisionNoteRequest d) {
        return d == null ? new DecisionNoteRequest(null) : d;
    }
}
