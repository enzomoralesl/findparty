package com.findparty.api.service.auth;

import com.findparty.api.dto.request.auth.LoginRequest;
import com.findparty.api.dto.request.auth.RefreshRequest;
import com.findparty.api.dto.request.auth.RegisterRequest;
import com.findparty.api.dto.response.auth.TokenResponse;
import com.findparty.api.dto.response.user.UserProfileResponse;
import com.findparty.api.exception.UnauthorizedException;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.JwtTokenService;
import com.findparty.api.service.user.UserService;
import org.jspecify.annotations.Nullable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    /** Hash de uma senha qualquer: usado para gastar o mesmo tempo quando o usuário não existe. */
    private final String dummyHash;

    private final UserRepository users;
    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final RefreshTokenService refreshTokens;

    public AuthService(UserRepository users, UserService userService, PasswordEncoder passwordEncoder,
                       JwtTokenService jwtTokenService, RefreshTokenService refreshTokens) {
        this.users = users;
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.refreshTokens = refreshTokens;
        this.dummyHash = passwordEncoder.encode("timing-equalizer-password");
    }

    public UserProfileResponse register(RegisterRequest request) {
        return userService.register(request);
    }

    /** Falha sempre com o mesmo 401 genérico: não revela se o login existe. */
    @Transactional
    public TokenResponse login(LoginRequest request, @Nullable String userAgent, @Nullable String ip) {
        User user = users.findActiveByLogin(request.login().strip()).orElse(null);
        if (user == null) {
            passwordEncoder.matches(request.password(), dummyHash);
            throw badCredentials();
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash()) || !user.isActive()) {
            throw badCredentials();
        }
        return tokensFor(user, refreshTokens.issueNew(user, userAgent, ip));
    }

    @Transactional(noRollbackFor = UnauthorizedException.class)
    public TokenResponse refresh(RefreshRequest request, @Nullable String userAgent, @Nullable String ip) {
        RefreshTokenService.Rotation rotation = refreshTokens.rotate(request.refreshToken(), userAgent, ip);
        return tokensFor(rotation.user(), rotation.refreshToken());
    }

    @Transactional
    public void logout(User user, RefreshRequest request) {
        refreshTokens.revoke(request.refreshToken(), user.getId());
    }

    @Transactional
    public void logoutAll(User user) {
        refreshTokens.revokeAll(user.getId());
    }

    private TokenResponse tokensFor(User user, RefreshTokenService.IssuedRefreshToken refresh) {
        JwtTokenService.IssuedToken access = jwtTokenService.issue(user);
        return TokenResponse.bearer(access.value(), access.expiresInSeconds(), refresh.value(), refresh.expiresInSeconds());
    }

    private static UnauthorizedException badCredentials() {
        return new UnauthorizedException("invalid-credentials", "Login ou senha inválidos");
    }
}
