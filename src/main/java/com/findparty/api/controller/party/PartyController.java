package com.findparty.api.controller.party;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import com.findparty.api.config.WebConfig;
import com.findparty.api.dto.request.party.CancelPartyRequest;
import com.findparty.api.dto.request.party.PartyCreateRequest;
import com.findparty.api.dto.request.party.PartySearchParams;
import com.findparty.api.dto.request.party.PartyUpdateRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.GenreResponse;
import com.findparty.api.dto.response.party.PartyResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.party.PartySearchService;
import com.findparty.api.service.party.PartyService;
import com.findparty.api.service.user.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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
@Tag(name = "Festas")
public class PartyController {

    private final PartyService partyService;
    private final PartySearchService searchService;
    private final CurrentUserService currentUser;

    public PartyController(PartyService partyService, PartySearchService searchService, CurrentUserService currentUser) {
        this.partyService = partyService;
        this.searchService = searchService;
        this.currentUser = currentUser;
    }

    @GetMapping("/parties")
    @Operation(summary = "Busca festas publicadas",
            description = "Filtros: city, from, to, lat+lng+radiusKm, genres, priceMax, free, ageRating, q. "
                    + "sort = date | popularity | rating | distance (exige lat/lng).")
    public PageResponse<PartySummaryResponse> search(@ParameterObject @Valid @ModelAttribute PartySearchParams params,
                                                     @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return searchService.search(params, pageable);
    }

    @GetMapping("/parties/today")
    @Operation(summary = "Acontecendo hoje (exige city ou lat/lng)")
    public PageResponse<PartySummaryResponse> today(@ParameterObject @Valid @ModelAttribute PartySearchParams params,
                                                    @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return searchService.today(params, pageable);
    }

    @GetMapping("/parties/this-weekend")
    @Operation(summary = "Este fim de semana: sexta 18h a domingo 23h59 (exige city ou lat/lng)")
    public PageResponse<PartySummaryResponse> thisWeekend(@ParameterObject @Valid @ModelAttribute PartySearchParams params,
                                                          @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return searchService.thisWeekend(params, pageable);
    }

    @GetMapping("/parties/trending")
    @Operation(summary = "Em alta: mais likes/favoritos/\"vou\" recentes")
    public PageResponse<PartySummaryResponse> trending(@ParameterObject @Valid @ModelAttribute PartySearchParams params,
                                                       @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return searchService.trending(params, pageable);
    }

    @GetMapping("/parties/{id}")
    @Operation(summary = "Detalhe da festa (com o estado do usuário logado, se houver)")
    public PartyResponse get(@PathVariable UUID id, @CurrentUser @Nullable AuthenticatedUser me) {
        return partyService.get(id, currentUser.optional(me).orElse(null));
    }

    @PostMapping("/parties")
    @PreAuthorize("hasAnyRole('ORGANIZER', 'ADMIN')")
    @Operation(summary = "Cria uma festa (rascunho, ou publicada com publish=true)")
    public ResponseEntity<PartyResponse> create(@CurrentUser AuthenticatedUser me,
                                                @Valid @RequestBody PartyCreateRequest request) {
        PartyResponse created = partyService.create(currentUser.require(me), request);
        return ResponseEntity.created(URI.create(WebConfig.API_PREFIX + "/parties/" + created.id())).body(created);
    }

    @PatchMapping("/parties/{id}")
    @Operation(summary = "Edita a festa (dono ou ADMIN; importadas só ADMIN)")
    public PartyResponse update(@PathVariable UUID id, @CurrentUser AuthenticatedUser me,
                                @Valid @RequestBody PartyUpdateRequest request) {
        return partyService.update(currentUser.require(me), id, request);
    }

    @PostMapping("/parties/{id}/publish")
    @Operation(summary = "Publica um rascunho")
    public PartyResponse publish(@PathVariable UUID id, @CurrentUser AuthenticatedUser me) {
        return partyService.publish(currentUser.require(me), id);
    }

    @PostMapping("/parties/{id}/cancel")
    @Operation(summary = "Cancela uma festa publicada")
    public PartyResponse cancel(@PathVariable UUID id, @CurrentUser AuthenticatedUser me,
                                @Valid @RequestBody(required = false) @Nullable CancelPartyRequest request) {
        return partyService.cancel(currentUser.require(me), id, request == null ? new CancelPartyRequest(null) : request);
    }

    @DeleteMapping("/parties/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Exclui um rascunho")
    public void delete(@PathVariable UUID id, @CurrentUser AuthenticatedUser me) {
        partyService.deleteDraft(currentUser.require(me), id);
    }

    @GetMapping("/genres")
    @Tag(name = "Gêneros")
    @Operation(summary = "Gêneros musicais disponíveis")
    public List<GenreResponse> genres() {
        return searchService.genres();
    }
}
