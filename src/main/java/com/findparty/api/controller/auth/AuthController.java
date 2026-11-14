package com.findparty.api.controller.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import com.findparty.api.dto.request.auth.LoginRequest;
import com.findparty.api.dto.request.auth.RefreshRequest;
import com.findparty.api.dto.request.auth.RegisterRequest;
import com.findparty.api.dto.response.auth.TokenResponse;
import com.findparty.api.dto.response.user.UserProfileResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.auth.AuthService;
import com.findparty.api.service.user.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
@Tag(name = "Autenticação")
public class AuthController {

    private final AuthService authService;
    private final CurrentUserService currentUser;

    public AuthController(AuthService authService, CurrentUserService currentUser) {
        this.authService = authService;
        this.currentUser = currentUser;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cria uma conta (papel USER)")
    public UserProfileResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    @Operation(summary = "Login com e-mail ou username; retorna access + refresh token")
    public TokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return authService.login(request, http.getHeader(HttpHeaders.USER_AGENT), http.getRemoteAddr());
    }

    @PostMapping("/refresh")
    @Operation(summary = "Troca o refresh token por um novo par (rotação)")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request, HttpServletRequest http) {
        return authService.refresh(request, http.getHeader(HttpHeaders.USER_AGENT), http.getRemoteAddr());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Invalida o refresh token (sessão atual)")
    public void logout(@CurrentUser AuthenticatedUser me, @Valid @RequestBody RefreshRequest request) {
        authService.logout(currentUser.require(me), request);
    }

    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Invalida todos os refresh tokens do usuário")
    public void logoutAll(@CurrentUser AuthenticatedUser me) {
        authService.logoutAll(currentUser.require(me));
    }
}
