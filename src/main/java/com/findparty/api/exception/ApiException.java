package com.findparty.api.exception;

import java.net.URI;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * Base das exceções de negócio. Já carrega um {@link ProblemDetail} (RFC 9457) com um {@code code}
 * legível por máquina; o Spring MVC o serializa direto como application/problem+json.
 */
public abstract class ApiException extends ErrorResponseException {

    public static final String PROBLEM_BASE = "https://findparty.app/problems/";

    protected ApiException(HttpStatus status, String code, String detail) {
        super(status, problem(status, code, detail), null);
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setType(URI.create(PROBLEM_BASE + code));
        pd.setTitle(status.getReasonPhrase());
        pd.setProperty("code", code);
        return pd;
    }

    public String getCode() {
        Object code = getBody().getProperties() == null ? null : getBody().getProperties().get("code");
        return String.valueOf(code);
    }
}
