package com.findparty.api.service.user;

import java.util.Optional;

import com.findparty.api.exception.UnauthorizedException;
import com.findparty.api.model.user.User;
import com.findparty.api.repository.user.UserRepository;
import com.findparty.api.security.AuthenticatedUser;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Resolve o usuário do token para a entidade (garante que a conta ainda está ativa). */
@Service
@Transactional(readOnly = true)
public class CurrentUserService {

    private final UserRepository users;

    public CurrentUserService(UserRepository users) {
        this.users = users;
    }

    public User require(@Nullable AuthenticatedUser principal) {
        if (principal == null) {
            throw new UnauthorizedException("unauthorized", "Autenticação necessária");
        }
        User user = users.findActiveByPublicId(principal.id())
                .filter(User::isActive)
                .orElseThrow(() -> new UnauthorizedException("account-inactive", "Conta inexistente ou desativada"));
        // O papel viaja no JWT. Se ele mudou no banco (promoção, rebaixamento), o token está defasado:
        // o cliente recebe 401 e deve chamar /auth/refresh para obter um token com o papel atual.
        if (user.getRole() != principal.role()) {
            throw new UnauthorizedException("token-stale", "Seu papel mudou; renove o token em /auth/refresh");
        }
        return user;
    }

    public Optional<User> optional(@Nullable AuthenticatedUser principal) {
        if (principal == null) {
            return Optional.empty();
        }
        return users.findActiveByPublicId(principal.id()).filter(User::isActive);
    }
}
