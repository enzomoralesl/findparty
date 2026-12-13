package com.findparty.api.controller.rating;

import java.util.UUID;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.common.PageQuery;
import com.findparty.api.dto.request.rating.RatingReplyRequest;
import com.findparty.api.dto.request.rating.RatingRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.rating.RatingResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.rating.RatingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/parties/{id}/ratings")
@Tag(name = "Avaliações")
public class RatingController {

    private final RatingService ratingService;

    public RatingController(RatingService ratingService) {
        this.ratingService = ratingService;
    }

    @GetMapping
    @Operation(summary = "Avaliações da festa; sort = createdAt (padrão) | score")
    public PageResponse<RatingResponse> list(@PathVariable UUID id,
                                             @RequestParam(defaultValue = "createdAt") String sort,
                                             @CurrentUser @Nullable AuthenticatedUser me,
                                             @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return ratingService.listForParty(id, sort, me, page.toPageable());
    }

    @PutMapping("/me")
    @Operation(summary = "Cria ou edita minha avaliação (após o fim, até 60 dias, com \"fui\" marcado)")
    public ResponseEntity<RatingResponse> upsert(@PathVariable UUID id, @CurrentUser AuthenticatedUser me,
                                                 @Valid @RequestBody RatingRequest request) {
        RatingService.Result result = ratingService.upsert(me, id, request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.rating());
    }

    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove minha avaliação")
    public void delete(@PathVariable UUID id, @CurrentUser AuthenticatedUser me) {
        ratingService.deleteMine(me, id);
    }

    @PutMapping("/{ratingId}/reply")
    @Operation(summary = "Resposta pública do organizador a uma avaliação")
    public RatingResponse reply(@PathVariable UUID id, @PathVariable UUID ratingId, @CurrentUser AuthenticatedUser me,
                                @Valid @RequestBody RatingReplyRequest request) {
        return ratingService.reply(me, id, ratingId, request);
    }

    @DeleteMapping("/{ratingId}/reply")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove a resposta do organizador")
    public void deleteReply(@PathVariable UUID id, @PathVariable UUID ratingId, @CurrentUser AuthenticatedUser me) {
        ratingService.deleteReply(me, id, ratingId);
    }
}
