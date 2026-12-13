package com.findparty.api.service.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.request.auth.ForgotPasswordRequest;
import com.findparty.api.dto.request.auth.ResetPasswordRequest;
import com.findparty.api.dto.request.auth.TokenRequest;
import com.findparty.api.dto.request.user.ChangeEmailRequest;
import com.findparty.api.dto.request.user.ChangeUsernameRequest;
import com.findparty.api.dto.response.user.UserProfileResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.mapper.UserMapper;
import com.findparty.api.model.user.User;
import com.findparty.api.model.user.UserToken;
import com.findparty.api.model.user.UserTokenType;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.service.mail.AccountMailer;
import com.findparty.api.service.user.CurrentUserService;
import com.findparty.api.service.user.UsernamePolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Operações de conta que dependem de um link enviado por e-mail (verificação, redefinição de senha, troca de
 * e-mail) e a troca de username.
 */
@Service
public class AccountService {

    private final UserRepository users;
    private final UserTokenService tokens;
    private final RefreshTokenService refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final CurrentUserService currentUser;
    private final UsernamePolicy usernamePolicy;
    private final AccountMailer mailer;
    private final UserMapper mapper;
    private final AppProperties props;
    private final Clock clock;

    public AccountService(UserRepository users, UserTokenService tokens, RefreshTokenService refreshTokens,
                          PasswordEncoder passwordEncoder, CurrentUserService currentUser,
                          UsernamePolicy usernamePolicy, AccountMailer mailer, UserMapper mapper,
                          AppProperties props, Clock clock) {
        this.users = users;
        this.tokens = tokens;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.currentUser = currentUser;
        this.usernamePolicy = usernamePolicy;
        this.mailer = mailer;
        this.mapper = mapper;
        this.props = props;
        this.clock = clock;
    }

    /** Emite o token de verificação e envia o e-mail. Chamado também no cadastro. */
    @Transactional
    public void sendVerification(User user) {
        String token = tokens.issue(user, UserTokenType.EMAIL_VERIFICATION, null, props.auth().emailVerificationTtl());
        mailer.verification(user, token);
    }

    @Transactional
    public void resendVerification(AuthenticatedUser principal) {
        User me = currentUser.require(principal);
        if (me.isEmailVerified()) {
            throw new ConflictException("already-verified", "Seu e-mail já está verificado");
        }
        sendVerification(me);
    }

    @Transactional
    public void verifyEmail(TokenRequest request) {
        UserToken token = tokens.consume(request.token(), UserTokenType.EMAIL_VERIFICATION);
        token.getUser().markEmailVerified(clock.instant());
    }

    /** Responde sempre da mesma forma, exista ou não uma conta com o e-mail (não revela cadastros). */
    @Transactional
    public void forgotPassword(ForgotPasswordRequest request) {
        users.findActiveByEmail(request.email().strip())
                .filter(User::isActive)
                .ifPresent(user -> mailer.passwordReset(user,
                        tokens.issue(user, UserTokenType.PASSWORD_RESET, null, props.auth().passwordResetTtl())));
    }

    /**
     * Troca a senha, encerra todas as sessões e desbloqueia a conta. Quem usa o link provou que controla o
     * e-mail, então ele também fica verificado.
     */
    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        UserToken token = tokens.consume(request.token(), UserTokenType.PASSWORD_RESET);
        User user = token.getUser();
        if (!user.isActive()) {
            throw new BadRequestException("invalid-token", "Link inválido ou expirado");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.registerSuccessfulLogin();
        user.markEmailVerified(clock.instant());
        refreshTokens.revokeAll(user.getId());
    }

    /** O e-mail só muda depois de confirmado pelo link enviado ao novo endereço. */
    @Transactional
    public void requestEmailChange(AuthenticatedUser principal, ChangeEmailRequest request) {
        User me = currentUser.require(principal);
        if (!passwordEncoder.matches(request.password(), me.getPasswordHash())) {
            throw new BadRequestException("invalid-password", "Senha incorreta");
        }
        String newEmail = request.newEmail().strip().toLowerCase(Locale.ROOT);
        if (newEmail.equals(me.getEmail())) {
            throw new BadRequestException("same-email", "Este já é o e-mail da sua conta");
        }
        if (users.existsActiveEmail(newEmail)) {
            throw new ConflictException("email-taken", "E-mail já está em uso");
        }
        String token = tokens.issue(me, UserTokenType.EMAIL_CHANGE, newEmail, props.auth().emailChangeTtl());
        mailer.emailChange(me, newEmail, token);
    }

    @Transactional
    public void confirmEmailChange(TokenRequest request) {
        UserToken token = tokens.consume(request.token(), UserTokenType.EMAIL_CHANGE);
        String newEmail = token.getPayload();
        if (newEmail == null) {
            throw new BadRequestException("invalid-token", "Link inválido ou expirado");
        }
        // o endereço pode ter sido usado por outra conta entre o pedido e a confirmação
        if (users.existsActiveEmail(newEmail)) {
            throw new ConflictException("email-taken", "E-mail já está em uso");
        }
        token.getUser().changeEmail(newEmail, clock.instant());
    }

    /** Username pode mudar uma vez a cada {@code app.auth.username-change-interval} (30 dias). */
    @Transactional
    public UserProfileResponse changeUsername(AuthenticatedUser principal, ChangeUsernameRequest request) {
        User me = currentUser.require(principal);
        String username = usernamePolicy.normalize(request.username());
        if (username.equals(me.getUsername())) {
            return mapper.toProfile(me);
        }
        Instant now = clock.instant();
        Instant last = me.getUsernameChangedAt();
        if (last != null && last.plus(props.auth().usernameChangeInterval()).isAfter(now)) {
            throw new BusinessRuleException("username-change-too-soon", "O username só pode ser trocado a cada "
                    + props.auth().usernameChangeInterval().toDays() + " dias");
        }
        if (users.existsActiveUsername(username)) {
            throw new ConflictException("username-taken", "Username já está em uso");
        }
        me.changeUsername(username, now);
        return mapper.toProfile(me);
    }
}
