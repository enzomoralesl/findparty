package com.findparty.api.controller.user;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.common.PageQuery;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.AttendanceResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.dto.response.venue.VenueResponse;
import com.findparty.api.model.interaction.AttendanceStatus;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.block.BlockService;
import com.findparty.api.service.follow.FollowService;
import com.findparty.api.service.interaction.AttendanceService;
import com.findparty.api.service.interaction.FavoriteService;
import com.findparty.api.service.party.PartyService;
import com.findparty.api.service.venue.VenueService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Listas pessoais do usuário autenticado. */
@RestController
@RequestMapping("/users/me")
@Tag(name = "Usuários")
public class MeController {

    private final FavoriteService favoriteService;
    private final AttendanceService attendanceService;
    private final PartyService partyService;
    private final BlockService blockService;
    private final VenueService venueService;
    private final FollowService followService;

    public MeController(FavoriteService favoriteService, AttendanceService attendanceService,
                        PartyService partyService, BlockService blockService, VenueService venueService,
                        FollowService followService) {
        this.favoriteService = favoriteService;
        this.attendanceService = attendanceService;
        this.partyService = partyService;
        this.blockService = blockService;
        this.venueService = venueService;
        this.followService = followService;
    }

    @GetMapping("/follow-requests")
    @Operation(summary = "Pedidos para seguir a minha conta privada, mais antigos primeiro")
    public PageResponse<UserSummary> followRequests(@CurrentUser AuthenticatedUser me,
                                                    @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return followService.incomingRequests(me, page.toPageable());
    }

    @PostMapping("/follow-requests/{username}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Aceita o pedido: a pessoa passa a me seguir")
    public void acceptFollowRequest(@PathVariable String username, @CurrentUser AuthenticatedUser me) {
        followService.acceptRequest(me, username);
    }

    @DeleteMapping("/follow-requests/{username}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Recusa o pedido")
    public void rejectFollowRequest(@PathVariable String username, @CurrentUser AuthenticatedUser me) {
        followService.rejectRequest(me, username);
    }

    @DeleteMapping("/followers/{username}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove um seguidor (numa conta privada ele precisa pedir de novo para voltar)")
    public void removeFollower(@PathVariable String username, @CurrentUser AuthenticatedUser me) {
        followService.removeFollower(me, username);
    }

    @GetMapping("/favorites")
    @Operation(summary = "Meus favoritos; when = upcoming (padrão) | past | all")
    public PageResponse<PartySummaryResponse> favorites(@CurrentUser AuthenticatedUser me,
                                                        @RequestParam(required = false) @Nullable String when,
                                                        @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return favoriteService.mine(me, when, page.toPageable());
    }

    @GetMapping("/attendances")
    @Operation(summary = "Festas em que marquei \"vou\" ou \"fui\"")
    public PageResponse<AttendanceResponse> attendances(@CurrentUser AuthenticatedUser me,
                                                        @RequestParam(required = false) @Nullable AttendanceStatus status,
                                                        @RequestParam(required = false) @Nullable String when,
                                                        @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return attendanceService.mine(me, status, when, page.toPageable());
    }

    @GetMapping("/parties")
    @Operation(summary = "Festas que organizo (inclui rascunhos)")
    public PageResponse<PartySummaryResponse> myParties(@CurrentUser AuthenticatedUser me,
                                                        @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return partyService.mine(me, page.toPageable());
    }

    @GetMapping("/blocks")
    @Operation(summary = "Usuários que bloqueei")
    public PageResponse<UserSummary> blocked(@CurrentUser AuthenticatedUser me,
                                             @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return blockService.blocked(me, page.toPageable());
    }

    @GetMapping("/venues")
    @Operation(summary = "Locais que sigo")
    public PageResponse<VenueResponse> followedVenues(@CurrentUser AuthenticatedUser me,
                                                      @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return venueService.followed(me, page.toPageable());
    }
}
