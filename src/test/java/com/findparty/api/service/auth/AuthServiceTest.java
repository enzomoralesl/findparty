package com.findparty.api.service.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import com.findparty.api.dto.request.auth.LoginRequest;
import com.findparty.api.exception.UnauthorizedException;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.JwtTokenService;
import com.findparty.api.service.mail.AccountMailer;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.service.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.props;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** props(): 5 senhas erradas seguidas bloqueiam a conta por 15 minutos. */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    /** Encoder de teste: o "hash" é o texto com um prefixo. */
    static final PasswordEncoder PLAIN = new PasswordEncoder() {
        @Override
        public String encode(CharSequence raw) {
            return "hash:" + raw;
        }

        @Override
        public boolean matches(CharSequence raw, String encoded) {
            return encoded.equals("hash:" + raw);
        }
    };

    /** Relógio que o teste adianta. */
    static class MutableClock extends Clock {
        Instant now = NOW;

        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @Mock UserRepository users;
    @Mock UserService userService;
    @Mock JwtTokenService jwtTokenService;
    @Mock RefreshTokenService refreshTokens;
    @Mock CurrentUserService currentUser;
    @Mock AccountMailer mailer;

    MutableClock clock = new MutableClock();
    AuthService service;
    User alice;

    @BeforeEach
    void setUp() {
        service = new AuthService(users, userService, PLAIN, jwtTokenService, refreshTokens, currentUser, mailer,
                props(), clock);
        alice = user(1, "alice", Role.USER);
        alice.setPasswordHash(PLAIN.encode("Senha@1234"));
        lenient().when(users.findActiveByLogin("alice")).thenReturn(Optional.of(alice));
        lenient().when(jwtTokenService.issue(any())).thenReturn(new JwtTokenService.IssuedToken("access", 900));
        lenient().when(refreshTokens.issueNew(any(), any(), any()))
                .thenReturn(new RefreshTokenService.IssuedRefreshToken("refresh", 2_592_000));
    }

    private void wrongPassword() {
        assertThatThrownBy(() -> service.login(new LoginRequest("alice", "errada"), "ua", "1.2.3.4"))
                .isInstanceOf(UnauthorizedException.class)
                .satisfies(e -> assertThat(((UnauthorizedException) e).getCode()).isEqualTo("invalid-credentials"));
    }

    @Test
    void correctPasswordLogsIn() {
        var tokens = service.login(new LoginRequest(" alice ", "Senha@1234"), "ua", "1.2.3.4");

        assertThat(tokens.accessToken()).isEqualTo("access");
        assertThat(tokens.refreshToken()).isEqualTo("refresh");
    }

    @Test
    void fiveWrongPasswordsLockTheAccountAndWarnTheOwnerOnce() {
        for (int i = 0; i < 4; i++) {
            wrongPassword();
        }
        assertThat(alice.isLocked(clock.instant())).isFalse();
        verify(mailer, never()).accountLocked(any(), any());

        wrongPassword();

        assertThat(alice.isLocked(clock.instant())).isTrue();
        assertThat(alice.getLockedUntil()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        verify(mailer, times(1)).accountLocked(alice, Duration.ofMinutes(15));
    }

    @Test
    void lockedAccountRejectsEvenTheCorrectPasswordWithTheSameGenericError() {
        for (int i = 0; i < 5; i++) {
            wrongPassword();
        }

        assertThatThrownBy(() -> service.login(new LoginRequest("alice", "Senha@1234"), "ua", "1.2.3.4"))
                .isInstanceOf(UnauthorizedException.class)
                .satisfies(e -> assertThat(((UnauthorizedException) e).getCode()).isEqualTo("invalid-credentials"));
        verify(refreshTokens, never()).issueNew(any(), any(), any());
    }

    @Test
    void lockExpiresAndASuccessfulLoginClearsTheCounter() {
        for (int i = 0; i < 5; i++) {
            wrongPassword();
        }
        clock.now = NOW.plus(Duration.ofMinutes(16));

        service.login(new LoginRequest("alice", "Senha@1234"), "ua", "1.2.3.4");

        assertThat(alice.getLockedUntil()).isNull();
        // a contagem recomeça do zero: quatro novos erros ainda não bloqueiam
        for (int i = 0; i < 4; i++) {
            wrongPassword();
        }
        assertThat(alice.isLocked(clock.instant())).isFalse();
    }

    @Test
    void successBeforeTheLimitResetsTheCounter() {
        for (int i = 0; i < 4; i++) {
            wrongPassword();
        }
        service.login(new LoginRequest("alice", "Senha@1234"), "ua", "1.2.3.4");
        for (int i = 0; i < 4; i++) {
            wrongPassword();
        }

        assertThat(alice.isLocked(clock.instant())).isFalse();
    }

    @Test
    void unknownLoginAndBannedAccountGetTheSameError() {
        when(users.findActiveByLogin("ninguem")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.login(new LoginRequest("ninguem", "Senha@1234"), "ua", "1.2.3.4"))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("Login ou senha inválidos");

        alice.setEnabled(false);
        assertThatThrownBy(() -> service.login(new LoginRequest("alice", "Senha@1234"), "ua", "1.2.3.4"))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("Login ou senha inválidos");
    }
}
