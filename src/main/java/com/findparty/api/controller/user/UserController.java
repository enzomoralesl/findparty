package com.findparty.api.controller.user;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.common.PageQuery;
import com.findparty.api.dto.request.user.ChangeEmailRequest;
import com.findparty.api.dto.request.user.ChangePasswordRequest;
import com.findparty.api.dto.request.user.ChangeUsernameRequest;
import com.findparty.api.dto.request.user.DeleteAccountRequest;
import com.findparty.api.dto.request.user.UpdateProfileRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.party.PartySummaryResponse;
import com.findparty.api.dto.response.post.PostResponse;
import com.findparty.api.dto.response.rating.RatingResponse;
import com.findparty.api.dto.response.user.PublicProfileResponse;
import com.findparty.api.dto.response.user.UserDataExport;
import com.findparty.api.dto.response.user.UserProfileResponse;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.auth.AccountService;
import com.findparty.api.service.party.PartyService;
import com.findparty.api.service.post.PostService;
import com.findparty.api.service.rating.RatingService;
import com.findparty.api.service.user.DataExportService;
import com.findparty.api.service.user.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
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
@RequestMapping("/users")
@Tag(name = "Usuários")
public class UserController {

    private final UserService userService;
    private final AccountService accountService;
    private final DataExportService dataExportService;
    private final RatingService ratingService;
    private final PostService postService;
    private final PartyService partyService;

    public UserController(UserService userService, AccountService accountService, DataExportService dataExportService,
                          RatingService ratingService, PostService postService, PartyService partyService) {
        this.userService = userService;
        this.accountService = accountService;
        this.dataExportService = dataExportService;
        this.ratingService = ratingService;
        this.postService = postService;
        this.partyService = partyService;
    }

    @GetMapping
    @Operation(summary = "Busca pessoas por nome ou username (mínimo de 2 caracteres)")
    public PageResponse<UserSummary> search(@CurrentUser AuthenticatedUser me, @RequestParam String q,
                                            @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return userService.search(me, q, page.toPageable());
    }

    @GetMapping("/me")
    @Operation(summary = "Meu perfil (com e-mail, papel e preferências)")
    public UserProfileResponse me(@CurrentUser AuthenticatedUser me) {
        return userService.me(me);
    }

    @PatchMapping("/me")
    @Operation(summary = "Atualiza meu perfil (campos nulos são ignorados)")
    public UserProfileResponse updateMe(@CurrentUser AuthenticatedUser me, @Valid @RequestBody UpdateProfileRequest request) {
        return userService.updateMe(me, request);
    }

    @PutMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Troca a senha e encerra as outras sessões")
    public void changePassword(@CurrentUser AuthenticatedUser me, @Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(me, request);
    }

    @PutMapping("/me/username")
    @Operation(summary = "Troca o username (uma vez a cada 30 dias)")
    public UserProfileResponse changeUsername(@CurrentUser AuthenticatedUser me,
                                              @Valid @RequestBody ChangeUsernameRequest request) {
        return accountService.changeUsername(me, request);
    }

    @PostMapping("/me/email")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Pede a troca de e-mail; ela só vale após a confirmação pelo link enviado ao novo endereço")
    public void requestEmailChange(@CurrentUser AuthenticatedUser me, @Valid @RequestBody ChangeEmailRequest request) {
        accountService.requestEmailChange(me, request);
    }

    @GetMapping("/me/export")
    @Operation(summary = "Exporta os meus dados pessoais (LGPD)")
    public UserDataExport export(@CurrentUser AuthenticatedUser me) {
        return dataExportService.export(me);
    }

    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Exclui minha conta (soft delete + anonimização); exige a senha")
    public void deleteMe(@CurrentUser AuthenticatedUser me, @Valid @RequestBody DeleteAccountRequest request) {
        userService.deleteMe(me, request);
    }

    @GetMapping("/{username}")
    @Operation(summary = "Perfil público com contadores e a relação de quem está logado (followStatus)",
            description = "Conta banida responde 404 (exceto para ADMIN). Em conta privada os dados do perfil "
                    + "aparecem, mas as listas dele só para os seguidores aprovados.")
    public PublicProfileResponse profile(@PathVariable String username, @CurrentUser @Nullable AuthenticatedUser me) {
        return userService.publicProfile(username, me);
    }

    @GetMapping("/{username}/parties")
    @Operation(summary = "Festas organizadas pelo usuário; when = upcoming (padrão) | past")
    public PageResponse<PartySummaryResponse> parties(@PathVariable String username,
                                                      @RequestParam(required = false) @Nullable String when,
                                                      @CurrentUser @Nullable AuthenticatedUser me,
                                                      @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return partyService.byOrganizer(username, when, me, page.toPageable());
    }

    @GetMapping("/{username}/ratings")
    @Operation(summary = "Avaliações feitas pelo usuário (conta privada: só para seguidores aprovados)")
    public PageResponse<RatingResponse> ratings(@PathVariable String username,
                                                @CurrentUser @Nullable AuthenticatedUser me,
                                                @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return ratingService.listForUsername(username, me, page.toPageable());
    }

    @GetMapping("/{username}/posts")
    @Operation(summary = "Posts do usuário (conta privada: só para seguidores aprovados)")
    public PageResponse<PostResponse> posts(@PathVariable String username,
                                            @CurrentUser @Nullable AuthenticatedUser me,
                                            @ParameterObject @Valid @ModelAttribute PageQuery page) {
        return postService.listForUsername(username, me, page.toPageable());
    }
}
