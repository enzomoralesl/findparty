package com.findparty.api.exception;

import org.springframework.http.HttpStatus;

/** Requisição bem-formada, mas que viola uma regra de negócio (422). */
public class BusinessRuleException extends ApiException {

    public BusinessRuleException(String code, String detail) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, code, detail);
    }
}
