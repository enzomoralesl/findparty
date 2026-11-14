package com.findparty.api.exception;

import org.springframework.http.HttpStatus;

public class NotFoundException extends ApiException {

    public NotFoundException(String resource) {
        super(HttpStatus.NOT_FOUND, "not-found", resource + " não encontrado(a)");
    }
}
