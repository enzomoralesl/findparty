package com.findparty.api.controller.admin;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.admin.DecisionNoteRequest;
import com.findparty.api.dto.request.common.PageQuery;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.PartyClaimResponse;
import com.findparty.api.model.party.PartyClaimStatus;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.party.PartyClaimService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Reivindicações de festas importadas. */
@RestController
@RequestMapping("/admin/party-claims")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin")
public class AdminPartyClaimController {

    private final PartyClaimService claimService;

    public AdminPartyClaimController(PartyClaimService claimService) {
        this.claimService = claimService;
    }

    @GetMapping
    @Operation(summary = "Reivindicações por status (padrão PENDING), mais antigas primeiro")
    public PageResponse<PartyClaimResponse> list(@RequestParam(defaultValue = "PENDING") PartyClaimStatus status,
                                                 @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return claimService.list(status, page.toPageable());
    }

    @PostMapping("/{claimId}/approve")
    @Operation(summary = "Aprova: o reivindicante passa a ser o organizador da festa")
    public PartyClaimResponse approve(@PathVariable Long claimId, @CurrentUser AuthenticatedUser me,
                                      @Valid @RequestBody(required = false) @Nullable DecisionNoteRequest decision) {
        return claimService.decide(me, claimId, true, decision == null ? new DecisionNoteRequest(null) : decision);
    }

    @PostMapping("/{claimId}/reject")
    @Operation(summary = "Rejeita a reivindicação")
    public PartyClaimResponse reject(@PathVariable Long claimId, @CurrentUser AuthenticatedUser me,
                                     @Valid @RequestBody(required = false) @Nullable DecisionNoteRequest decision) {
        return claimService.decide(me, claimId, false, decision == null ? new DecisionNoteRequest(null) : decision);
    }
}
