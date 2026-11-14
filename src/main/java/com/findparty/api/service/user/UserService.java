package com.findparty.api.service.user;

import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.findparty.api.dto.request.admin.RoleChangeRequest;
import com.findparty.api.dto.request.auth.RegisterRequest;
import com.findparty.api.dto.request.media.PresignUploadRequest.UploadPurpose;
import com.findparty.api.dto.request.user.ChangePasswordRequest;
import com.findparty.api.dto.request.user.DeleteAccountRequest;
import com.findparty.api.dto.request.user.UpdateProfileRequest;
import com.findparty.api.dto.response.common.PageResponse;
import com.findparty.api.dto.response.user.AdminUserResponse;
import com.findparty.api.dto.response.user.PublicProfileResponse;
import com.findparty.api.dto.response.user.UserProfileResponse;
import com.findparty.api.exception.BadRequestException;
import com.findparty.api.exception.ConflictException;
import com.findparty.api.exception.NotFoundException;
import com.findparty.api.mapper.UserMapper;
import com.findparty.api.model.user.Role;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.follow.FollowRepository;
import com.findparty.api.repository.interaction.FavoriteRepository;
import com.findparty.api.repository.rating.RatingRepository;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.service.auth.RefreshTokenService;
import com.findparty.api.service.media.MediaService;
import com.findparty.api.util.TextUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    /** Usernames que colidiriam com rotas ou confundiriam usuários. */
    static final Set<String> RESERVED_USERNAMES = Set.of("me", "admin", "administrator", "root", "support",
            "suporte", "findparty", "api", "null", "undefined", "deleted");

    private final UserRepository users;
    private final FollowRepository follows;
    private final FavoriteRepository favorites;
    private final RatingRepository ratings;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokens;
    private final MediaService media;
    private final UserMapper mapper;
    private final Clock clock;

    public UserService(UserRepository users, FollowRepository follows, FavoriteRepository favorites,
                       RatingRepository ratings, PasswordEncoder passwordEncoder, RefreshTokenService refreshTokens,
                       MediaService media, UserMapper mapper, Clock clock) {
        this.users = users;
        this.follows = follows;
        this.favorites = favorites;
        this.ratings = ratings;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokens = refreshTokens;
        this.media = media;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional
    public UserProfileResponse register(RegisterRequest req) {
        String username = req.username().strip().toLowerCase(Locale.ROOT);
        String email = req.email().strip().toLowerCase(Locale.ROOT);
        if (RESERVED_USERNAMES.contains(username) || username.startsWith("deleted_")) {
            throw new BadRequestException("username-reserved", "Este username não está disponível");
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
        return mapper.toProfile(users.saveAndFlush(user));
    }

    @Transactional(readOnly = true)
    public UserProfileResponse me(User me) {
        return mapper.toProfile(me);
    }

    @Transactional
    public UserProfileResponse updateMe(User me, UpdateProfileRequest req) {
        User user = reload(me);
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
        return mapper.toProfile(user);
    }

    @Transactional
    public void changePassword(User me, ChangePasswordRequest req) {
        User user = reload(me);
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("invalid-password", "Senha atual incorreta");
        }
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        refreshTokens.revokeAll(user.getId());
    }

    @Transactional
    public void deleteMe(User me, DeleteAccountRequest req) {
        User user = reload(me);
        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new BadRequestException("invalid-password", "Senha incorreta");
        }
        softDelete(user);
    }

    @Transactional(readOnly = true)
    public PublicProfileResponse publicProfile(String username, @Nullable User viewer) {
        User user = users.findActiveByUsername(username).orElseThrow(() -> new NotFoundException("Usuário"));
        var counters = new PublicProfileResponse.Counters(
                follows.countByFolloweeId(user.getId()),
                follows.countByFollowerId(user.getId()),
                favorites.countByUserId(user.getId()),
                ratings.countByUserId(user.getId()));
        Boolean followedByMe = viewer == null ? null
                : follows.existsByFollowerIdAndFolloweeId(viewer.getId(), user.getId());
        return mapper.toPublicProfile(user, counters, followedByMe);
    }

    @Transactional(readOnly = true)
    public User requireActiveByUsername(String username) {
        return users.findActiveByUsername(username).orElseThrow(() -> new NotFoundException("Usuário"));
    }

    // ---------------- admin ----------------

    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> adminSearch(@Nullable String q, Pageable pageable) {
        String term = q == null ? "" : q.strip();
        return PageResponse.of(users.search(term, pageable), mapper::toAdmin);
    }

    @Transactional
    public AdminUserResponse changeRole(User admin, Long userId, RoleChangeRequest req) {
        User user = requireById(userId);
        if (user.getId().equals(admin.getId()) && req.role() != Role.ADMIN) {
            throw new BadRequestException("self-demotion", "Um administrador não pode remover o próprio papel de ADMIN");
        }
        user.setRole(req.role());
        refreshTokens.revokeAll(user.getId());
        log.info("Papel do usuário {} alterado para {} por {}", user.getId(), req.role(), admin.getId());
        return mapper.toAdmin(user);
    }

    @Transactional
    public AdminUserResponse setEnabled(User admin, Long userId, boolean enabled) {
        User user = requireById(userId);
        if (user.getId().equals(admin.getId())) {
            throw new BadRequestException("self-ban", "Você não pode desativar a própria conta por aqui");
        }
        user.setEnabled(enabled);
        if (!enabled) {
            refreshTokens.revokeAll(user.getId());
        }
        return mapper.toAdmin(user);
    }

    @Transactional
    public void adminDelete(User admin, Long userId) {
        User user = requireById(userId);
        if (user.getId().equals(admin.getId())) {
            throw new BadRequestException("self-delete", "Use DELETE /users/me para excluir a própria conta");
        }
        softDelete(user);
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
        users.save(admin);
        log.info("ADMIN inicial criado: {}", username);
    }

    private void softDelete(User user) {
        follows.deleteAllInvolving(user.getId());
        refreshTokens.revokeAll(user.getId());
        user.anonymizeAndDelete(clock.instant());
    }

    private User requireById(Long id) {
        return users.findById(id).filter(u -> !u.isDeleted()).orElseThrow(() -> new NotFoundException("Usuário"));
    }

    /** Reanexa o usuário à transação atual (o recebido pode vir de outra transação). */
    private User reload(User me) {
        return users.findById(me.getId()).orElseThrow(() -> new NotFoundException("Usuário"));
    }
}
