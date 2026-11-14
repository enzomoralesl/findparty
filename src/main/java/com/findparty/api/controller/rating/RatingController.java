package com.findparty.api.controller.rating;

import java.util.UUID;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.rating.RatingRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.rating.RatingResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.rating.RatingService;
import com.findparty.api.service.user.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Avaliações")
public class RatingController {

    private final RatingService ratingService;
    private final CurrentUserService currentUser;

    public RatingController(RatingService ratingService, CurrentUserService currentUser) {
        this.ratingService = ratingService;
        this.currentUser = currentUser;
    }

    @GetMapping("/parties/{id}/ratings")
    @Operation(summary = "Avaliações da festa; sort = createdAt (padrão) | score")
    public PageResponse<RatingResponse> list(@PathVariable UUID id,
                                             @RequestParam(defaultValue = "createdAt") String sort,
                                             @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ratingService.listForParty(id, sort, pageable);
    }

    @PutMapping("/parties/{id}/ratings/me")
    @Operation(summary = "Cria ou edita minha avaliação (só após o fim e com \"fui\" marcado)")
    public ResponseEntity<RatingResponse> upsert(@PathVariable UUID id, @CurrentUser AuthenticatedUser me,
                                                 @Valid @RequestBody RatingRequest request) {
        RatingService.Result result = ratingService.upsert(currentUser.require(me), id, request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.rating());
    }

    @DeleteMapping("/parties/{id}/ratings/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove minha avaliação")
    public void delete(@PathVariable UUID id, @CurrentUser AuthenticatedUser me) {
        ratingService.deleteMine(currentUser.require(me), id);
    }
}
