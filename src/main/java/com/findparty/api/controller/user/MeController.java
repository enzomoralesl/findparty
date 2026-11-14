package com.findparty.api.controller.user;

import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.AttendanceResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.model.interaction.AttendanceStatus;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.interaction.AttendanceService;
import com.findparty.api.service.interaction.FavoriteService;
import com.findparty.api.service.party.PartyService;
import com.findparty.api.service.user.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Listas pessoais do usuário autenticado. */
@RestController
@RequestMapping("/users/me")
@Tag(name = "Usuários")
public class MeController {

    private final FavoriteService favoriteService;
    private final AttendanceService attendanceService;
    private final PartyService partyService;
    private final CurrentUserService currentUser;

    public MeController(FavoriteService favoriteService, AttendanceService attendanceService,
                        PartyService partyService, CurrentUserService currentUser) {
        this.favoriteService = favoriteService;
        this.attendanceService = attendanceService;
        this.partyService = partyService;
        this.currentUser = currentUser;
    }

    @GetMapping("/favorites")
    @Operation(summary = "Meus favoritos; when = upcoming (padrão) | past | all")
    public PageResponse<PartySummaryResponse> favorites(@CurrentUser AuthenticatedUser me,
                                                        @RequestParam(required = false) @Nullable String when,
                                                        @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return favoriteService.mine(currentUser.require(me), when, pageable);
    }

    @GetMapping("/attendances")
    @Operation(summary = "Festas em que marquei \"vou\" ou \"fui\"")
    public PageResponse<AttendanceResponse> attendances(@CurrentUser AuthenticatedUser me,
                                                        @RequestParam(required = false) @Nullable AttendanceStatus status,
                                                        @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return attendanceService.mine(currentUser.require(me), status, pageable);
    }

    @GetMapping("/parties")
    @Operation(summary = "Festas que organizo (inclui rascunhos)")
    public PageResponse<PartySummaryResponse> myParties(@CurrentUser AuthenticatedUser me,
                                                        @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return partyService.mine(currentUser.require(me), pageable);
    }
}
