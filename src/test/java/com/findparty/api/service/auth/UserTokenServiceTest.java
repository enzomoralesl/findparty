package com.findparty.api.service.auth;

import java.time.Duration;
import java.util.Optional;

import com.findparty.api.exception.BadRequestException;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.model.user.UserToken;
import com.findparty.api.model.user.UserTokenType;
import com.findparty.api.repository.user.UserTokenRepository;
import com.findparty.api.util.Tokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserTokenServiceTest {

    @Mock UserTokenRepository tokens;

    UserTokenService service;
    User alice;

    @BeforeEach
    void setUp() {
        service = new UserTokenService(tokens, fixedClock());
        alice = user(1, "alice", Role.USER);
    }

    private UserToken stored(String raw, UserTokenType type, Duration ttl) {
        UserToken token = new UserToken(alice, type, Tokens.sha256Hex(raw), null, NOW.plus(ttl));
        when(tokens.findByHashForUpdate(Tokens.sha256Hex(raw))).thenReturn(Optional.of(token));
        return token;
    }

    @Test
    void issueStoresOnlyTheHashAndReplacesPreviousUnusedTokens() {
        String raw = service.issue(alice, UserTokenType.PASSWORD_RESET, null, Duration.ofHours(1));

        ArgumentCaptor<UserToken> saved = ArgumentCaptor.forClass(UserToken.class);
        InOrder order = inOrder(tokens);
        order.verify(tokens).deleteUnused(1L, UserTokenType.PASSWORD_RESET);
        order.verify(tokens).save(saved.capture());
        UserToken token = saved.getValue();
        assertThat(raw).hasSizeGreaterThanOrEqualTo(43); // 256 bits em Base64 URL-safe
        assertThat(ReflectionTestUtils.getField(token, "tokenHash")).isEqualTo(Tokens.sha256Hex(raw)).isNotEqualTo(raw);
        assertThat(token.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(1)));
        assertThat(token.getType()).isEqualTo(UserTokenType.PASSWORD_RESET);
    }

    @Test
    void twoIssuesNeverRepeatTheValue() {
        String first = service.issue(alice, UserTokenType.EMAIL_VERIFICATION, null, Duration.ofHours(48));
        String second = service.issue(alice, UserTokenType.EMAIL_VERIFICATION, null, Duration.ofHours(48));

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void tokenIsSingleUse() {
        UserToken token = stored("abc", UserTokenType.EMAIL_VERIFICATION, Duration.ofHours(1));

        assertThat(service.consume("abc", UserTokenType.EMAIL_VERIFICATION)).isSameAs(token);

        assertThat(token.isUsable(NOW)).isFalse();
        assertThatThrownBy(() -> service.consume("abc", UserTokenType.EMAIL_VERIFICATION))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void tokenOfAnotherTypeIsRejected() {
        UserToken token = stored("abc", UserTokenType.EMAIL_VERIFICATION, Duration.ofHours(1));

        // um link de verificação não serve para redefinir a senha
        assertThatThrownBy(() -> service.consume("abc", UserTokenType.PASSWORD_RESET))
                .isInstanceOf(BadRequestException.class);
        assertThat(token.isUsable(NOW)).isTrue();
    }

    @Test
    void expiredOrUnknownTokenIsRejectedWithTheSameError() {
        stored("velho", UserTokenType.PASSWORD_RESET, Duration.ofSeconds(-1));
        when(tokens.findByHashForUpdate(Tokens.sha256Hex("inexistente"))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.consume("velho", UserTokenType.PASSWORD_RESET))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Link inválido ou expirado");
        assertThatThrownBy(() -> service.consume("inexistente", UserTokenType.PASSWORD_RESET))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Link inválido ou expirado");
    }
}
