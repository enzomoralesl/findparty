package com.findparty.api.controller.venue;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;

import com.findparty.api.config.WebConfig;
import com.findparty.api.dto.request.common.PageQuery;
import com.findparty.api.dto.request.venue.VenueRequest;
import com.findparty.api.dto.request.venue.VenueUpdateRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.dto.response.venue.VenueResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.venue.VenueService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/venues")
@Tag(name = "Locais")
public class VenueController {

    private final VenueService venueService;

    public VenueController(VenueService venueService) {
        this.venueService = venueService;
    }

    @GetMapping
    @Operation(summary = "Busca locais por nome (q) e/ou cidade; os mais seguidos primeiro")
    public PageResponse<VenueResponse> search(@RequestParam(required = false) @Nullable String q,
                                              @RequestParam(required = false) @Nullable String city,
                                              @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return venueService.search(q, city, page.toPageable());
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ORGANIZER', 'ADMIN')")
    @Operation(summary = "Cadastra um local")
    public ResponseEntity<VenueResponse> create(@CurrentUser AuthenticatedUser me, @Valid @RequestBody VenueRequest request) {
        VenueResponse created = venueService.create(me, request);
        return ResponseEntity.created(URI.create(WebConfig.API_PREFIX + "/venues/" + created.id())).body(created);
    }

    @GetMapping("/{venueId}")
    @Operation(summary = "Página do local")
    public VenueResponse get(@PathVariable UUID venueId, @CurrentUser @Nullable AuthenticatedUser me) {
        return venueService.get(venueId, me);
    }

    @PatchMapping("/{venueId}")
    @Operation(summary = "Edita o local (quem cadastrou ou ADMIN)")
    public VenueResponse update(@PathVariable UUID venueId, @CurrentUser AuthenticatedUser me,
                                @Valid @RequestBody VenueUpdateRequest request) {
        return venueService.update(me, venueId, request);
    }

    @GetMapping("/{venueId}/parties")
    @Operation(summary = "Festas do local; when = upcoming (padrão) | past")
    public PageResponse<PartySummaryResponse> parties(@PathVariable UUID venueId,
                                                      @RequestParam(required = false) @Nullable String when,
                                                      @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return venueService.parties(venueId, when, page.toPageable());
    }

    @PutMapping("/{venueId}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Seguir o local (avisa das festas anunciadas nele)")
    public void follow(@PathVariable UUID venueId, @CurrentUser AuthenticatedUser me) {
        venueService.follow(me, venueId);
    }

    @DeleteMapping("/{venueId}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Deixar de seguir o local")
    public void unfollow(@PathVariable UUID venueId, @CurrentUser AuthenticatedUser me) {
        venueService.unfollow(me, venueId);
    }
}
