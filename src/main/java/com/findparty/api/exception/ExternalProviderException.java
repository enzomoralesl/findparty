package com.findparty.api.exception;

import java.time.Duration;

import org.jspecify.annotations.Nullable;

/** Falha ao falar com um provedor de eventos externo. Não é exposta como resposta HTTP. */
public class ExternalProviderException extends RuntimeException {

    public enum Kind {
        /** 429, 5xx, timeout: vale tentar de novo. */
        RETRYABLE,
        /** 401/403: credencial inválida, aborta a execução. */
        AUTH,
        /** Outros 4xx: erro da requisição. */
        CLIENT
    }

    private final Kind kind;
    private final @Nullable Duration retryAfter;

    public ExternalProviderException(Kind kind, String message, @Nullable Duration retryAfter, @Nullable Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.retryAfter = retryAfter;
    }

    public Kind getKind() {
        return kind;
    }

    public @Nullable Duration getRetryAfter() {
        return retryAfter;
    }

    /** Subclasse marcadora usada como filtro do @Retryable. */
    public static class Retryable extends ExternalProviderException {
        public Retryable(String message, @Nullable Duration retryAfter, @Nullable Throwable cause) {
            super(Kind.RETRYABLE, message, retryAfter, cause);
        }
    }
}
