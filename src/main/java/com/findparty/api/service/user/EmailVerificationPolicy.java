package com.findparty.api.service.user;

import com.findparty.api.config.AppProperties;
import com.findparty.api.exception.ForbiddenActionException;
import com.findparty.api.model.user.User;
import org.springframework.stereotype.Component;

/**
 * Com {@code app.auth.require-verified-email=true} (padrão em produção), só contas com e-mail verificado
 * publicam conteúdo (comentários, posts, avaliações, denúncias) e pedem para virar organizador.
 */
@Component
public class EmailVerificationPolicy {

    private final boolean required;

    public EmailVerificationPolicy(AppProperties props) {
        this.required = props.auth().requireVerifiedEmail();
    }

    public void requireVerified(User user) {
        if (required && !user.isEmailVerified()) {
            throw new ForbiddenActionException("email-not-verified",
                    "Confirme seu e-mail para usar este recurso. Dá para pedir um novo link nas configurações da conta");
        }
    }
}
