package com.findparty.api.controller.party;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import com.findparty.api.config.WebConfig;
import com.findparty.api.dto.request.common.PageQuery;
import com.findparty.api.dto.request.party.CancelPartyRequest;
import com.findparty.api.dto.request.party.PartyClaimRequest;
import com.findparty.api.dto.request.party.PartyCreateRequest;
import com.findparty.api.dto.request.party.PartySearchParams;
import com.findparty.api.dto.request.party.PartyUpdateRequest;
import com.findparty.api.dto.request.party.PostponePartyRequest;
import com.findparty.api.dto.request.party.RepeatPartyRequest;
import com.findparty.api.dto.request.party.ReschedulePartyRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.GenreResponse;
import com.findparty.api.dto.response.party.PartyClaimResponse;
import com.findparty.api.dto.response.party.PartyResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.party.PartyClaimService;
import com.findparty.api.service.party.PartySearchService;
import com.findparty.api.service.party.PartyService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Festas")
public class PartyController {

    private final PartyService partyService;
    private final PartySearchService searchService;
    private final PartyClaimService claimService;

    public PartyController(PartyService partyService, PartySearchService searchService, PartyClaimService claimService) {
        this.partyService = partyService;
        this.searchService = searchService;
        this.claimService = claimService;
    }

    @GetMapping("/parties")
    @Operation(summary = "Busca festas publicadas",
            description = "Filtros: city, from, to, raio (lat+lng+radiusKm), área do mapa (minLat, minLng, maxLat, "
                    + "maxLng), genres, priceMax, free, ageRating, q, organizer, venueId. "
                    + "sort = date | popularity | rating | distance (exige lat/lng).")
    public PageResponse<PartySummaryResponse> search(@ParameterObject @Valid @ModelAttribute PartySearchParams params,
                                                     @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return searchService.search(params, page.toPageable());
    }

    @GetMapping("/parties/today")
    @Operation(summary = "Acontecendo hoje, no fuso de cada festa (exige city, lat/lng ou área do mapa)")
    public PageResponse<PartySummaryResponse> today(@ParameterObject @Valid @ModelAttribute PartySearchParams params,
                                                    @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return searchService.today(params, page.toPageable());
    }

    @GetMapping("/parties/this-weekend")
    @Operation(summary = "Este fim de semana: sexta 18h a domingo 23h59, no fuso de cada festa")
    public PageResponse<PartySummaryResponse> thisWeekend(@ParameterObject @Valid @ModelAttribute PartySearchParams params,
                                                          @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return searchService.thisWeekend(params, page.toPageable());
    }

    @GetMapping("/parties/trending")
    @Operation(summary = "Em alta: mais likes, favoritos e \"vou\" recentes")
    public PageResponse<PartySummaryResponse> trending(@ParameterObject @Valid @ModelAttribute PartySearchParams params,
                                                       @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return searchService.trending(params, page.toPageable());
    }

    @GetMapping("/parties/{id}")
    @Operation(summary = "Detalhe da festa (com o estado do usuário logado, se houver)")
    public PartyResponse get(@PathVariable UUID id, @CurrentUser @Nullable AuthenticatedUser me) {
        return partyService.get(id, me);
    }

    @GetMapping("/parties/{id}/series")
    @Operation(summary = "Datas da mesma série (festas repetidas)")
    public List<PartySummaryResponse> series(@PathVariable UUID id, @CurrentUser @Nullable AuthenticatedUser me) {
        return partyService.series(id, me);
    }

    @PostMapping("/parties")
    @PreAuthorize("hasAnyRole('ORGANIZER', 'ADMIN')")
    @Operation(summary = "Cria uma festa (rascunho, ou publicada com publish=true)")
    public ResponseEntity<PartyResponse> create(@CurrentUser AuthenticatedUser me,
                                                @Valid @RequestBody PartyCreateRequest request) {
        PartyResponse created = partyService.create(me, request);
        return ResponseEntity.created(URI.create(WebConfig.API_PREFIX + "/parties/" + created.id())).body(created);
    }

    @PatchMapping("/parties/{id}")
    @Operation(summary = "Edita a festa (organizador dono ou ADMIN)")
    public PartyResponse update(@PathVariable UUID id, @CurrentUser AuthenticatedUser me,
                                @Valid @RequestBody PartyUpdateRequest request) {
        return partyService.update(me, id, request);
    }

    @PostMapping("/parties/{id}/publish")
    @Operation(summary = "Publica um rascunho")
    public PartyResponse publish(@PathVariable UUID id, @CurrentUser AuthenticatedUser me) {
        return partyService.publish(me, id);
    }

    @PostMapping("/parties/{id}/postpone")
    @Operation(summary = "Adia a festa sem nova data (sai das buscas e avisa quem ia)")
    public PartyResponse postpone(@PathVariable UUID id, @CurrentUser AuthenticatedUser me,
                                  @Valid @RequestBody(required = false) @Nullable PostponePartyRequest request) {
        return partyService.postpone(me, id, request == null ? new PostponePartyRequest(null) : request);
    }

    @PostMapping("/parties/{id}/reschedule")
    @Operation(summary = "Dá a nova data a uma festa adiada; ela volta a ficar publicada")
    public PartyResponse reschedule(@PathVariable UUID id, @CurrentUser AuthenticatedUser me,
                                    @Valid @RequestBody ReschedulePartyRequest request) {
        return partyService.reschedule(me, id, request);
    }

    @PostMapping("/parties/{id}/cancel")
    @Operation(summary = "Cancela uma festa publicada ou adiada")
    public PartyResponse cancel(@PathVariable UUID id, @CurrentUser AuthenticatedUser me,
                                @Valid @RequestBody(required = false) @Nullable CancelPartyRequest request) {
        return partyService.cancel(me, id, request == null ? new CancelPartyRequest(null) : request);
    }

    @PostMapping("/parties/{id}/repeat")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Repete a festa nas próximas datas (semanal, quinzenal ou mensal)")
    public List<PartySummaryResponse> repeat(@PathVariable UUID id, @CurrentUser AuthenticatedUser me,
                                             @Valid @RequestBody RepeatPartyRequest request) {
        return partyService.repeat(me, id, request);
    }

    @PostMapping("/parties/{id}/claims")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Reivindica uma festa importada (aprovação por um ADMIN)")
    public PartyClaimResponse claim(@PathVariable UUID id, @CurrentUser AuthenticatedUser me,
                                    @Valid @RequestBody PartyClaimRequest request) {
        return claimService.create(me, id, request);
    }

    @DeleteMapping("/parties/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Exclui um rascunho")
    public void delete(@PathVariable UUID id, @CurrentUser AuthenticatedUser me) {
        partyService.deleteDraft(me, id);
    }

    @GetMapping("/genres")
    @Tag(name = "Gêneros")
    @Operation(summary = "Gêneros musicais disponíveis")
    public List<GenreResponse> genres() {
        return searchService.genres();
    }
}
