package com.findparty.api.service.auth;

import java.time.Clock;
import java.time.Instant;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.request.auth.LoginRequest;
import com.findparty.api.dto.request.auth.RefreshRequest;
import com.findparty.api.dto.request.auth.RegisterRequest;
import com.findparty.api.dto.response.auth.TokenResponse;
import com.findparty.api.dto.response.user.UserProfileResponse;
import com.findparty.api.exception.UnauthorizedException;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.JwtTokenService;
import com.findparty.api.service.mail.AccountMailer;
import com.findparty.api.service.user.CurrentUserService;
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
    private final CurrentUserService currentUser;
    private final AccountMailer mailer;
    private final AppProperties props;
    private final Clock clock;

    public AuthService(UserRepository users, UserService userService, PasswordEncoder passwordEncoder,
                       JwtTokenService jwtTokenService, RefreshTokenService refreshTokens,
                       CurrentUserService currentUser, AccountMailer mailer, AppProperties props, Clock clock) {
        this.users = users;
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.refreshTokens = refreshTokens;
        this.currentUser = currentUser;
        this.mailer = mailer;
        this.props = props;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("timing-equalizer-password");
    }

    public UserProfileResponse register(RegisterRequest request) {
        return userService.register(request);
    }

    /**
     * Falha sempre com o mesmo 401 genérico: não revela se o login existe nem se a conta está bloqueada.
     * Depois de {@code app.auth.max-failed-logins} senhas erradas seguidas a conta fica bloqueada por
     * {@code app.auth.lock-duration} e o dono é avisado por e-mail. A transação não é desfeita no 401, para
     * a contagem de falhas ser gravada.
     */
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public TokenResponse login(LoginRequest request, @Nullable String userAgent, @Nullable String ip) {
        User user = users.findActiveByLogin(request.login().strip()).orElse(null);
        Instant now = clock.instant();
        if (user == null || user.isLocked(now)) {
            passwordEncoder.matches(request.password(), dummyHash);
            throw badCredentials();
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            if (user.registerFailedLogin(now, props.auth().maxFailedLogins(), props.auth().lockDuration())) {
                mailer.accountLocked(user, props.auth().lockDuration());
            }
            throw badCredentials();
        }
        if (!user.isActive()) {
            throw badCredentials();
        }
        user.registerSuccessfulLogin();
        return tokensFor(user, refreshTokens.issueNew(user, userAgent, ip));
    }

    @Transactional(noRollbackFor = UnauthorizedException.class)
    public TokenResponse refresh(RefreshRequest request, @Nullable String userAgent, @Nullable String ip) {
        RefreshTokenService.Rotation rotation = refreshTokens.rotate(request.refreshToken(), userAgent, ip);
        return tokensFor(rotation.user(), rotation.refreshToken());
    }

    @Transactional
    public void logout(AuthenticatedUser principal, RefreshRequest request) {
        User me = currentUser.require(principal);
        refreshTokens.revoke(request.refreshToken(), me.getId());
    }

    @Transactional
    public void logoutAll(AuthenticatedUser principal) {
        User me = currentUser.require(principal);
        refreshTokens.revokeAll(me.getId());
    }

    private TokenResponse tokensFor(User user, RefreshTokenService.IssuedRefreshToken refresh) {
        JwtTokenService.IssuedToken access = jwtTokenService.issue(user);
        return TokenResponse.bearer(access.value(), access.expiresInSeconds(), refresh.value(), refresh.expiresInSeconds());
    }

    private static UnauthorizedException badCredentials() {
        return new UnauthorizedException("invalid-credentials", "Login ou senha inválidos");
    }
}
