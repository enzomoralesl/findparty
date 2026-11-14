package com.findparty.api.controller.interaction;

import java.util.UUID;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.attendance.AttendanceRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.AttendanceResponse;
import com.findparty.api.dto.response.party.FavoriteResponse;
import com.findparty.api.dto.response.party.LikeResponse;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.model.interaction.AttendanceStatus;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.interaction.AttendanceService;
import com.findparty.api.service.interaction.FavoriteService;
import com.findparty.api.service.interaction.PartyLikeService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Like, favorito e presença ("vou"/"fui") numa festa. PUT/DELETE idempotentes. */
@RestController
@RequestMapping("/parties/{id}")
@Tag(name = "Interações")
public class PartyInteractionController {

    private final PartyLikeService likeService;
    private final FavoriteService favoriteService;
    private final AttendanceService attendanceService;
    private final CurrentUserService currentUser;

    public PartyInteractionController(PartyLikeService likeService, FavoriteService favoriteService,
                                      AttendanceService attendanceService, CurrentUserService currentUser) {
        this.likeService = likeService;
        this.favoriteService = favoriteService;
        this.attendanceService = attendanceService;
        this.currentUser = currentUser;
    }

    @PutMapping("/like")
    @Operation(summary = "Curtir")
    public LikeResponse like(@PathVariable UUID id, @CurrentUser AuthenticatedUser me) {
        return likeService.like(currentUser.require(me), id);
    }

    @DeleteMapping("/like")
    @Operation(summary = "Descurtir")
    public LikeResponse unlike(@PathVariable UUID id, @CurrentUser AuthenticatedUser me) {
        return likeService.unlike(currentUser.require(me), id);
    }

    @PutMapping("/favorite")
    @Operation(summary = "Adicionar aos favoritos")
    public FavoriteResponse favorite(@PathVariable UUID id, @CurrentUser AuthenticatedUser me) {
        return favoriteService.add(currentUser.require(me), id);
    }

    @DeleteMapping("/favorite")
    @Operation(summary = "Remover dos favoritos")
    public FavoriteResponse unfavorite(@PathVariable UUID id, @CurrentUser AuthenticatedUser me) {
        return favoriteService.remove(currentUser.require(me), id);
    }

    @PutMapping("/attendance")
    @Operation(summary = "Marcar \"vou\" (GOING, antes do fim) ou \"fui\" (ATTENDED, até 30 dias após o fim)")
    public AttendanceResponse attendance(@PathVariable UUID id, @CurrentUser AuthenticatedUser me,
                                         @Valid @RequestBody AttendanceRequest request) {
        return attendanceService.set(currentUser.require(me), id, request.status());
    }

    @DeleteMapping("/attendance")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Desmarcar presença (\"fui\" não pode ser removido se houver avaliação)")
    public void removeAttendance(@PathVariable UUID id, @CurrentUser AuthenticatedUser me) {
        attendanceService.remove(currentUser.require(me), id);
    }

    @GetMapping("/attendees")
    @Operation(summary = "Quem vai / quem foi (prioriza quem eu sigo)")
    public PageResponse<UserSummary> attendees(@PathVariable UUID id,
                                               @RequestParam(defaultValue = "GOING") AttendanceStatus status,
                                               @CurrentUser @Nullable AuthenticatedUser me,
                                               @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return attendanceService.attendees(id, status, currentUser.optional(me).orElse(null), pageable);
    }
}
