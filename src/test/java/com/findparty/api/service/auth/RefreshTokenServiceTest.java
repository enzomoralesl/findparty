package com.findparty.api.service.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.findparty.api.exception.UnauthorizedException;
import com.findparty.api.model.user.RefreshToken;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.user.RefreshTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.props;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock RefreshTokenRepository tokens;

    RefreshTokenService service;
    User user;

    @BeforeEach
    void setUp() {
        service = new RefreshTokenService(tokens, props(), fixedClock());
        user = user(1, "me", Role.USER);
    }

    @Test
    void rotationRevokesCurrentAndIssuesNewTokenInSameFamily() {
        UUID family = UUID.randomUUID();
        RefreshToken current = new RefreshToken(user, RefreshTokenService.hash("raw"), family,
                NOW.plus(Duration.ofDays(1)), null, null);
        when(tokens.findByHashForUpdate(RefreshTokenService.hash("raw"))).thenReturn(Optional.of(current));
        when(tokens.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var rotation = service.rotate("raw", "ua", "127.0.0.1");

        assertThat(current.isRevoked()).isTrue();
        assertThat(rotation.refreshToken().value()).isNotEqualTo("raw");
        assertThat(rotation.user()).isSameAs(user);
    }

    @Test
    void reuseOfRevokedTokenRevokesWholeFamily() {
        UUID family = UUID.randomUUID();
        RefreshToken revoked = new RefreshToken(user, RefreshTokenService.hash("old"), family,
                NOW.plus(Duration.ofDays(1)), null, null);
        revoked.revoke(NOW.minusSeconds(60), null);
        when(tokens.findByHashForUpdate(RefreshTokenService.hash("old"))).thenReturn(Optional.of(revoked));

        assertThatThrownBy(() -> service.rotate("old", null, null)).isInstanceOf(UnauthorizedException.class);
        verify(tokens).revokeFamily(eq(family), any(Instant.class));
        verify(tokens, never()).save(any());
    }

    @Test
    void expiredTokenIsRejected() {
        RefreshToken expired = new RefreshToken(user, RefreshTokenService.hash("exp"), UUID.randomUUID(),
                NOW.minusSeconds(1), null, null);
        when(tokens.findByHashForUpdate(RefreshTokenService.hash("exp"))).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.rotate("exp", null, null)).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void unknownTokenIsRejected() {
        when(tokens.findByHashForUpdate(any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.rotate("nope", null, null)).isInstanceOf(UnauthorizedException.class);
    }
}
