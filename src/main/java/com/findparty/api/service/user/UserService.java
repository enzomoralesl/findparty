package com.findparty.api.service.user;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.findparty.api.config.AppProperties;
import com.findparty.api.dto.request.admin.RoleChangeRequest;
import com.findparty.api.dto.request.auth.RegisterRequest;
import com.findparty.api.dto.request.media.PresignUploadRequest.UploadPurpose;
import com.findparty.api.dto.request.user.ChangePasswordRequest;
import com.findparty.api.dto.request.user.DeleteAccountRequest;
import com.findparty.api.dto.request.user.UpdateProfileRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.user.AdminUserResponse;
import com.findparty.api.dto.response.user.FollowStatus;
import com.findparty.api.dto.response.user.PublicProfileResponse;
import com.findparty.api.dto.response.user.UserProfileResponse;
import com.findparty.api.dto.response.user.UserSummary;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.BusinessRuleException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.UserMapper;
import com.findparty.api.model.audit.ModerationActionType;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.follow.FollowRequestRepository;
import com.findparty.api.repository.interaction.FavoriteRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.AccountStatePolicy;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.ContentVisibilityPolicy;
import com.findparty.api.service.audit.AuditService;
import com.findparty.api.service.auth.AccountService;
import com.findparty.api.service.auth.RefreshTokenService;
import com.findparty.api.service.media.MediaService;
import com.findparty.api.util.TextUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cadastro, perfil e administração de usuários. O que acontece ao banir, reativar e excluir uma conta está no
 * {@link AccountLifecycleService}; quem vê um perfil é decidido pela {@link AccountStatePolicy}.
 */
@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);
    static final String AUDIT_TARGET = "USER";

    private final UserRepository users;
    private final FollowRepository follows;
    private final FollowRequestRepository followRequests;
    private final FavoriteRepository favorites;
    private final RatingRepository ratings;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokens;
    private final AccountService accountService;
    private final AccountLifecycleService lifecycle;
    private final AccountStatePolicy accounts;
    private final ContentVisibilityPolicy visibility;
    private final CurrentUserService currentUser;
    private final UsernamePolicy usernamePolicy;
    private final AuditService audit;
    private final MediaService media;
    private final UserMapper mapper;
    private final AppProperties props;
    private final Clock clock;

    public UserService(UserRepository users, FollowRepository follows, FollowRequestRepository followRequests,
                       FavoriteRepository favorites, RatingRepository ratings, PasswordEncoder passwordEncoder,
                       RefreshTokenService refreshTokens, AccountService accountService,
                       AccountLifecycleService lifecycle, AccountStatePolicy accounts,
                       ContentVisibilityPolicy visibility, CurrentUserService currentUser,
                       UsernamePolicy usernamePolicy, AuditService audit, MediaService media, UserMapper mapper,
                       AppProperties props, Clock clock) {
        this.users = users;
        this.follows = follows;
        this.followRequests = followRequests;
        this.favorites = favorites;
        this.ratings = ratings;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokens = refreshTokens;
        this.accountService = accountService;
        this.lifecycle = lifecycle;
        this.accounts = accounts;
        this.visibility = visibility;
        this.currentUser = currentUser;
        this.usernamePolicy = usernamePolicy;
        this.audit = audit;
        this.media = media;
        this.mapper = mapper;
        this.props = props;
        this.clock = clock;
    }

    /** A idade mínima é {@code app.signup.min-age} (padrão 18), calculada no fuso padrão. */
    @Transactional
    public UserProfileResponse register(RegisterRequest req) {
        String username = usernamePolicy.normalize(req.username());
        String email = req.email().strip().toLowerCase(Locale.ROOT);
        Instant now = clock.instant();

        LocalDate today = LocalDate.ofInstant(now, props.defaultTimezone());
        int age = Period.between(req.birthDate(), today).getYears();
        if (age < props.signup().minAge()) {
            throw new BusinessRuleException("under-age",
                    "É preciso ter pelo menos " + props.signup().minAge() + " anos para criar uma conta");
        }
        // checagem amigável; a constraint única no banco continua sendo a fonte da verdade (409 no handler)
        if (users.existsActiveUsername(username)) {
            throw new ConflictException("username-taken", "Username já está em uso");
        }
        if (users.existsActiveEmail(email)) {
            throw new ConflictException("email-taken", "E-mail já está em uso");
        }
        User user = new User(req.name().strip(), username, email, passwordEncoder.encode(req.password()),
                req.city().strip());
        user.setBio(TextUtils.blankToNull(req.bio()));
        user.setBirthDate(req.birthDate());
        user.acceptTerms(props.auth().termsVersion(), now);
        User saved = users.saveAndFlush(user);
        accountService.sendVerification(saved);
        return mapper.toProfile(saved);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse me(AuthenticatedUser principal) {
        return mapper.toProfile(currentUser.require(principal));
    }

    /**
     * Campos nulos são ignorados. Fechar a conta ({@code privateAccount = true}) mantém os seguidores atuais;
     * reabri-la aceita todos os pedidos pendentes.
     */
    @Transactional
    public UserProfileResponse updateMe(AuthenticatedUser principal, UpdateProfileRequest req) {
        User user = currentUser.require(principal);
        if (req.name() != null) {
            user.setName(req.name().strip());
        }
        if (req.city() != null) {
            user.setCity(req.city().strip());
        }
        if (req.bio() != null) {
            user.setBio(TextUtils.blankToNull(req.bio()));
        }
        if (req.photoKey() != null) {
            String key = TextUtils.blankToNull(req.photoKey());
            if (key != null) {
                media.requireOwnedKeys(user, UploadPurpose.AVATAR, List.of(key));
            }
            user.setPhotoKey(key);
        }
        if (req.attendanceVisibility() != null) {
            user.setAttendanceVisibility(req.attendanceVisibility());
        }
        if (req.privateAccount() != null && req.privateAccount() != user.isPrivateAccount()) {
            user.setPrivateAccount(req.privateAccount());
            if (!req.privateAccount()) {
                followRequests.promoteAllTo(user.getId());
                followRequests.deleteAllTo(user.getId());
            }
        }
        return mapper.toProfile(user);
    }

    @Transactional
    public void changePassword(AuthenticatedUser principal, ChangePasswordRequest req) {
        User user = currentUser.require(principal);
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("invalid-password", "Senha atual incorreta");
        }
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        refreshTokens.revokeAll(user.getId());
    }

    /** Exclusão da própria conta. Exige a senha; o que é cancelado e removido está no AccountLifecycleService. */
    @Transactional
    public void deleteMe(AuthenticatedUser principal, DeleteAccountRequest req) {
        User user = currentUser.require(principal);
        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new BadRequestException("invalid-password", "Senha incorreta");
        }
        lifecycle.delete(user, user.getId());
    }

    /**
     * Perfil público. Conta banida responde 404 (sem revelar que existe), exceto para ADMIN; entre duas pessoas
     * que se bloquearam, o perfil responde 404 nos dois sentidos. Em conta privada os dados do perfil aparecem, mas as listas dele só
     * para os seguidores aprovados.
     */
    @Transactional(readOnly = true)
    public PublicProfileResponse publicProfile(String username, @Nullable AuthenticatedUser viewerPrincipal) {
        User viewer = currentUser.optional(viewerPrincipal).orElse(null);
        User user = requireVisibleByUsername(username, viewer);
        var counters = new PublicProfileResponse.Counters(
                follows.countByFolloweeId(user.getId()),
                follows.countByFollowerId(user.getId()),
                favorites.countByUserId(user.getId()),
                ratings.countByUserId(user.getId()));
        return mapper.toPublicProfile(user, counters, followStatus(viewer, user), followsViewer(user, viewer));
    }

    /**
     * Busca de pessoas por nome ou username (mínimo de 2 caracteres). Contas banidas e excluídas não aparecem,
     * nem quem tem bloqueio com quem busca, em qualquer sentido. Contas privadas aparecem.
     */
    @Transactional(readOnly = true)
    public PageResponse<UserSummary> search(AuthenticatedUser principal, String q, Pageable pageable) {
        User me = currentUser.require(principal);
        String term = TextUtils.escapeLike(q.strip().toLowerCase(Locale.ROOT));
        if (term.length() < 2) {
            throw new BadRequestException("query-too-short", "Digite pelo menos 2 caracteres para buscar");
        }
        Page<User> page = users.searchPublic(term, visibility.viewerOf(me).blockFilterId(), pageable);
        return withFollowStatus(page, me);
    }

    /**
     * Uso interno de outros services: preenche {@code followedByMe} e {@code followStatus} da página inteira com
     * duas consultas. Sem usuário logado, os dois ficam nulos.
     */
    @Transactional(readOnly = true)
    public PageResponse<UserSummary> withFollowStatus(Page<User> page, @Nullable User viewer) {
        if (viewer == null || page.isEmpty()) {
            return PageResponse.of(page, u -> mapper.toSummary(u));
        }
        List<Long> ids = page.getContent().stream().map(User::getId).toList();
        Set<Long> followed = follows.findFolloweeIdsAmong(viewer.getId(), ids);
        Set<Long> requested = followRequests.findTargetIdsAmong(viewer.getId(), ids);
        return PageResponse.of(page, u -> mapper.toSummary(u, followed.contains(u.getId()) ? FollowStatus.FOLLOWING
                : requested.contains(u.getId()) ? FollowStatus.REQUESTED : FollowStatus.NONE));
    }

    /**
     * Uso interno de outros services: o usuário pelo username, se ele existe para quem está vendo
     * (ContentVisibilityPolicy). Conta excluída não existe; conta banida só existe para ADMIN; entre duas pessoas
     * que se bloquearam, uma não existe para a outra, nos dois sentidos.
     */
    @Transactional(readOnly = true)
    public User requireVisibleByUsername(String username, @Nullable User viewer) {
        return users.findActiveByUsername(username)
                .filter(user -> visibility.isProfileVisibleTo(user, viewer))
                .orElseThrow(() -> new NotFoundException("Usuário"));
    }

    /**
     * Como {@link #requireVisibleByUsername}, mas sem o efeito do bloqueio: quem bloqueou alguém precisa
     * continuar encontrando essa pessoa para desbloqueá-la, mesmo que ela também o tenha bloqueado.
     */
    @Transactional(readOnly = true)
    public User requireExistingByUsername(String username, @Nullable User viewer) {
        return users.findActiveByUsername(username)
                .filter(user -> accounts.isProfileVisibleTo(user, viewer))
                .orElseThrow(() -> new NotFoundException("Usuário"));
    }

    // ---------------- admin ----------------

    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> adminSearch(@Nullable String q, Pageable pageable) {
        String term = q == null ? "" : TextUtils.escapeLike(q.strip());
        return PageResponse.of(users.search(term, pageable), mapper::toAdmin);
    }

    /**
     * Muda o papel e encerra as sessões. Quem perde o papel ORGANIZER perde junto todos os poderes sobre as
     * próprias festas e locais (OrganizerPolicy); se voltar a ser organizador, recupera os mesmos recursos.
     */
    @Transactional
    public AdminUserResponse changeRole(AuthenticatedUser principal, Long userId, RoleChangeRequest req) {
        User admin = currentUser.require(principal);
        User user = requireById(userId);
        if (user.getId().equals(admin.getId()) && req.role() != Role.ADMIN) {
            throw new BadRequestException("self-demotion", "Um administrador não pode remover o próprio papel de ADMIN");
        }
        Role previous = user.getRole();
        lifecycle.changeRole(user, req.role());
        refreshTokens.revokeAll(user.getId());
        audit.record(admin, ModerationActionType.USER_ROLE_CHANGED, AUDIT_TARGET, user.getPublicId(),
                previous + " → " + req.role());
        return mapper.toAdmin(user);
    }

    /** Banir ou reativar. O banimento é reversível: ao reativar, o conteúdo e as festas suspensas voltam. */
    @Transactional
    public AdminUserResponse setEnabled(AuthenticatedUser principal, Long userId, boolean enabled) {
        User admin = currentUser.require(principal);
        User user = requireById(userId);
        if (user.getId().equals(admin.getId())) {
            throw new BadRequestException("self-ban", "Você não pode desativar a própria conta por aqui");
        }
        if (user.isEnabled() == enabled) {
            return mapper.toAdmin(user); // idempotente
        }
        if (enabled) {
            int resumed = lifecycle.unban(user, admin.getId());
            audit.record(admin, ModerationActionType.USER_ENABLED, AUDIT_TARGET, user.getPublicId(),
                    resumed + " festa(s) suspensa(s) de volta ao ar");
        } else {
            int suspended = lifecycle.ban(user, admin.getId());
            audit.record(admin, ModerationActionType.USER_DISABLED, AUDIT_TARGET, user.getPublicId(),
                    suspended + " festa(s) futura(s) suspensa(s)");
        }
        return mapper.toAdmin(user);
    }

    @Transactional
    public void adminDelete(AuthenticatedUser principal, Long userId) {
        User admin = currentUser.require(principal);
        User user = requireById(userId);
        if (user.getId().equals(admin.getId())) {
            throw new BadRequestException("self-delete", "Exclua a própria conta pelas configurações do perfil, não por aqui");
        }
        String username = user.getUsername();
        var publicId = user.getPublicId();
        int cancelled = lifecycle.delete(user, admin.getId());
        audit.record(admin, ModerationActionType.USER_DELETED, AUDIT_TARGET, publicId,
                "username " + username + "; " + cancelled + " festa(s) futura(s) cancelada(s)");
        log.info("Usuário {} removido pelo admin {}", userId, admin.getId());
    }

    /** Usado no bootstrap: cria o primeiro ADMIN se ainda não houver nenhum. */
    @Transactional
    public void ensureAdminExists(String email, String username, String password) {
        if (users.existsByRole(Role.ADMIN)) {
            return;
        }
        User admin = new User("Administrador", username.toLowerCase(Locale.ROOT), email.toLowerCase(Locale.ROOT),
                passwordEncoder.encode(password), "-");
        admin.setRole(Role.ADMIN);
        admin.markEmailVerified(clock.instant());
        users.save(admin);
        log.info("ADMIN inicial criado: {}", username);
    }

    private @Nullable FollowStatus followStatus(@Nullable User viewer, User subject) {
        if (viewer == null) {
            return null;
        }
        if (follows.existsByFollowerIdAndFolloweeId(viewer.getId(), subject.getId())) {
            return FollowStatus.FOLLOWING;
        }
        return followRequests.existsByRequesterIdAndTargetId(viewer.getId(), subject.getId())
                ? FollowStatus.REQUESTED : FollowStatus.NONE;
    }

    /** {@code subject} segue quem está vendo? Nulo sem usuário logado. */
    private @Nullable Boolean followsViewer(User subject, @Nullable User viewer) {
        return viewer == null ? null : follows.existsByFollowerIdAndFolloweeId(subject.getId(), viewer.getId());
    }

    private User requireById(Long id) {
        return users.findById(id).filter(u -> !u.isDeleted()).orElseThrow(() -> new NotFoundException("Usuário"));
    }
}
