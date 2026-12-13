package com.findparty.api.service.auth;

import java.time.Duration;
import java.util.Optional;

import com.findparty.api.dto.request.auth.ForgotPasswordRequest;
import com.findparty.api.dto.request.auth.ResetPasswordRequest;
import com.findparty.api.dto.request.auth.TokenRequest;
import com.findparty.api.dto.request.user.ChangeEmailRequest;
import com.findparty.api.dto.request.user.ChangeUsernameRequest;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.mapper.UserMapper;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.model.user.UserToken;
import com.findparty.api.model.user.UserTokenType;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.mail.AccountMailer;
import com.findparty.api.service.user.UsernamePolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static com.findparty.api.service.auth.AuthServiceTest.PLAIN;
import static com.findparty.api.support.TestFixtures.NOW;
import static com.findparty.api.support.TestFixtures.currentUser;
import static com.findparty.api.support.TestFixtures.fixedClock;
import static com.findparty.api.support.TestFixtures.principal;
import static com.findparty.api.support.TestFixtures.props;
import static com.findparty.api.support.TestFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock UserRepository users;
    @Mock UserTokenService tokens;
    @Mock RefreshTokenService refreshTokens;
    @Mock AccountMailer mailer;
    @Mock UserMapper mapper;

    AccountService service;
    User alice;

    @BeforeEach
    void setUp() {
        alice = user(1, "alice", Role.USER);
        alice.setPasswordHash(PLAIN.encode("Senha@1234"));
        service = new AccountService(users, tokens, refreshTokens, PLAIN, currentUser(alice), new UsernamePolicy(),
                mailer, mapper, props(), fixedClock());
    }

    private UserToken token(UserTokenType type, String payload) {
        return new UserToken(alice, type, "hash", payload, NOW.plus(Duration.ofHours(1)));
    }

    // ---------------- verificação de e-mail ----------------

    @Test
    void verificationLinkMarksTheEmailAsVerified() {
        when(tokens.consume("abc", UserTokenType.EMAIL_VERIFICATION))
                .thenReturn(token(UserTokenType.EMAIL_VERIFICATION, null));

        service.verifyEmail(new TokenRequest("abc"));

        assertThat(alice.isEmailVerified()).isTrue();
        assertThat(alice.getEmailVerifiedAt()).isEqualTo(NOW);
    }

    @Test
    void resendIsRefusedWhenAlreadyVerified() {
        alice.markEmailVerified(NOW);

        assertThatThrownBy(() -> service.resendVerification(principal(alice))).isInstanceOf(ConflictException.class);
        verifyNoInteractions(mailer);
    }

    @Test
    void resendIssuesANewTokenWithTheConfiguredTtl() {
        when(tokens.issue(alice, UserTokenType.EMAIL_VERIFICATION, null, Duration.ofHours(48))).thenReturn("novo");

        service.resendVerification(principal(alice));

        verify(mailer).verification(alice, "novo");
    }

    // ---------------- recuperação de senha ----------------

    @Test
    void forgotPasswordForAnUnknownEmailDoesNothingAndDoesNotFail() {
        when(users.findActiveByEmail("ninguem@test.dev")).thenReturn(Optional.empty());

        service.forgotPassword(new ForgotPasswordRequest("ninguem@test.dev"));

        verifyNoInteractions(tokens, mailer);
    }

    @Test
    void forgotPasswordSendsTheResetLink() {
        when(users.findActiveByEmail("alice@test.dev")).thenReturn(Optional.of(alice));
        when(tokens.issue(alice, UserTokenType.PASSWORD_RESET, null, Duration.ofHours(1))).thenReturn("reset-token");

        service.forgotPassword(new ForgotPasswordRequest(" alice@test.dev "));

        verify(mailer).passwordReset(alice, "reset-token");
    }

    @Test
    void bannedAccountDoesNotReceiveAResetLink() {
        alice.setEnabled(false);
        when(users.findActiveByEmail("alice@test.dev")).thenReturn(Optional.of(alice));

        service.forgotPassword(new ForgotPasswordRequest("alice@test.dev"));

        verifyNoInteractions(tokens, mailer);
    }

    @Test
    void resetChangesThePasswordEndsSessionsUnlocksAndVerifiesTheEmail() {
        alice.registerFailedLogin(NOW, 1, Duration.ofMinutes(15));
        assertThat(alice.isLocked(NOW)).isTrue();
        when(tokens.consume("reset-token", UserTokenType.PASSWORD_RESET))
                .thenReturn(token(UserTokenType.PASSWORD_RESET, null));

        service.resetPassword(new ResetPasswordRequest("reset-token", "NovaSenha@1"));

        assertThat(PLAIN.matches("NovaSenha@1", alice.getPasswordHash())).isTrue();
        assertThat(alice.isLocked(NOW)).isFalse();
        assertThat(alice.isEmailVerified()).isTrue();
        verify(refreshTokens).revokeAll(1L);
    }

    @Test
    void invalidResetTokenChangesNothing() {
        when(tokens.consume("velho", UserTokenType.PASSWORD_RESET))
                .thenThrow(new BadRequestException("invalid-token", "Link inválido ou expirado"));

        assertThatThrownBy(() -> service.resetPassword(new ResetPasswordRequest("velho", "NovaSenha@1")))
                .isInstanceOf(BadRequestException.class);
        assertThat(PLAIN.matches("Senha@1234", alice.getPasswordHash())).isTrue();
        verify(refreshTokens, never()).revokeAll(any());
    }

    // ---------------- troca de e-mail ----------------

    @Test
    void emailChangeNeedsThePasswordAndAFreeAddress() {
        assertThatThrownBy(() -> service.requestEmailChange(principal(alice),
                new ChangeEmailRequest("nova@test.dev", "errada")))
                .isInstanceOf(BadRequestException.class);

        when(users.existsActiveEmail("usada@test.dev")).thenReturn(true);
        assertThatThrownBy(() -> service.requestEmailChange(principal(alice),
                new ChangeEmailRequest("usada@test.dev", "Senha@1234")))
                .isInstanceOf(ConflictException.class);
        verifyNoInteractions(mailer);
    }

    @Test
    void emailOnlyChangesAfterTheConfirmationLink() {
        when(tokens.issue(alice, UserTokenType.EMAIL_CHANGE, "nova@test.dev", Duration.ofHours(24))).thenReturn("tok");

        service.requestEmailChange(principal(alice), new ChangeEmailRequest(" Nova@Test.dev ", "Senha@1234"));

        assertThat(alice.getEmail()).isEqualTo("alice@test.dev");
        verify(mailer).emailChange(alice, "nova@test.dev", "tok");

        when(tokens.consume("tok", UserTokenType.EMAIL_CHANGE))
                .thenReturn(token(UserTokenType.EMAIL_CHANGE, "nova@test.dev"));
        service.confirmEmailChange(new TokenRequest("tok"));

        assertThat(alice.getEmail()).isEqualTo("nova@test.dev");
        assertThat(alice.isEmailVerified()).isTrue();
    }

    @Test
    void confirmationFailsIfTheAddressWasTakenMeanwhile() {
        when(tokens.consume("tok", UserTokenType.EMAIL_CHANGE))
                .thenReturn(token(UserTokenType.EMAIL_CHANGE, "nova@test.dev"));
        when(users.existsActiveEmail("nova@test.dev")).thenReturn(true);

        assertThatThrownBy(() -> service.confirmEmailChange(new TokenRequest("tok")))
                .isInstanceOf(ConflictException.class);
        assertThat(alice.getEmail()).isEqualTo("alice@test.dev");
    }

    // ---------------- troca de username ----------------

    @Test
    void usernameChangesAndTheNextChangeHasToWait() {
        service.changeUsername(principal(alice), new ChangeUsernameRequest("Alice.Nova"));

        assertThat(alice.getUsername()).isEqualTo("alice.nova");
        assertThat(alice.getUsernameChangedAt()).isEqualTo(NOW);

        // o principal ainda carrega o id público; a segunda troca cai no intervalo de 30 dias
        assertThatThrownBy(() -> service.changeUsername(principal(alice), new ChangeUsernameRequest("outra.vez")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("30 dias");
        assertThat(alice.getUsername()).isEqualTo("alice.nova");
    }

    @Test
    void takenOrReservedUsernameIsRefused() {
        when(users.existsActiveUsername("bob")).thenReturn(true);

        assertThatThrownBy(() -> service.changeUsername(principal(alice), new ChangeUsernameRequest("bob")))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.changeUsername(principal(alice), new ChangeUsernameRequest("admin")))
                .isInstanceOf(BadRequestException.class);
        assertThat(alice.getUsername()).isEqualTo("alice");
    }

    @Test
    void sameUsernameIsANoOp() {
        service.changeUsername(principal(alice), new ChangeUsernameRequest("ALICE"));

        assertThat(alice.getUsernameChangedAt()).isNull();
        verify(users, never()).existsActiveUsername(any());
    }
}
