package com.findparty.api.exception;

import org.springframework.http.HttpStatus;

/** 410 Gone: o recurso existiu e foi retirado do ar de forma definitiva. */
public class GoneException extends ApiException {
    public GoneException(String code, String detail) {
        super(HttpStatus.GONE, code, detail);
    }
}
