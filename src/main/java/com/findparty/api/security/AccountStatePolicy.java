package com.findparty.api.security;

import com.findparty.api.exception.ConflictException;
import com.findparty.api.model.user.AccountState;
import com.findparty.api.model.user.User;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Regras que dependem do estado da conta (ATIVA, BANIDA, EXCLUIDA).
 * <ul>
 *   <li>Conta BANIDA fica oculta para todos, menos para ADMIN: perfil, posts, comentários e avaliações,
 *       inclusive pelo link direto. O banimento é reversível.</li>
 *   <li>Conta EXCLUIDA não tem perfil; os comentários e posts dela continuam no ar, anonimizados, para
 *       preservar as conversas.</li>
 *   <li>Fluxos de aprovação só valem entre contas ATIVAS.</li>
 * </ul>
 */
@Component
public class AccountStatePolicy {

    public AccountState stateOf(User user) {
        return user.accountState();
    }

    public boolean isActive(User user) {
        return user.accountState() == AccountState.ATIVA;
    }

    /** Só ADMIN enxerga contas banidas e o conteúdo delas. */
    public boolean seesBanned(@Nullable User viewer) {
        return viewer != null && viewer.isAdmin();
    }

    /** O perfil existe para quem está vendo? */
    public boolean isProfileVisibleTo(User subject, @Nullable User viewer) {
        return switch (subject.accountState()) {
            case ATIVA -> true;
            case BANIDA -> seesBanned(viewer);
            case EXCLUIDA -> false;
        };
    }

    /** O conteúdo (comentário, post, avaliação) deste autor aparece para quem está vendo? */
    public boolean isContentVisibleTo(User author, @Nullable User viewer) {
        return switch (author.accountState()) {
            case ATIVA, EXCLUIDA -> true;
            case BANIDA -> seesBanned(viewer);
        };
    }

    /** As avaliações de uma conta banida saem da média da festa enquanto durar o banimento. */
    public boolean countsTowardRatings(User author) {
        return author.accountState() == AccountState.ATIVA;
    }

    /**
     * Defesa dos fluxos de aprovação (solicitação de organizador, reivindicação de festa, pedido para
     * seguir): todas as contas envolvidas precisam estar ATIVAS no momento da decisão.
     */
    public void requireAllActive(User... involved) {
        for (User user : involved) {
            if (!isActive(user)) {
                throw new ConflictException("account-not-active",
                        "A conta envolvida não está mais ativa; o pedido não pode ser aprovado");
            }
        }
    }
}
