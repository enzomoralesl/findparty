package com.findparty.api.service.user;

import java.util.Locale;
import java.util.Set;

import com.findparty.api.exception.BadRequestException;
import org.springframework.stereotype.Component;

/** Usernames são gravados em minúsculas e não podem colidir com rotas nem se passar pela plataforma. */
@Component
public class UsernamePolicy {

    static final Set<String> RESERVED = Set.of("me", "admin", "administrator", "root", "support", "suporte",
            "findparty", "api", "null", "undefined", "deleted");

    /** Normaliza e valida; lança 400 {@code username-reserved} para nomes reservados. */
    public String normalize(String raw) {
        String username = raw.strip().toLowerCase(Locale.ROOT);
        if (RESERVED.contains(username) || username.startsWith("deleted_")) {
            throw new BadRequestException("username-reserved", "Este username não está disponível");
        }
        return username;
    }
}
