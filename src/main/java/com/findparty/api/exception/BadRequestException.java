package com.findparty.api.exception;

import org.springframework.http.HttpStatus;

public class BadRequestException extends ApiException {

    public BadRequestException(String code, String detail) {
        super(HttpStatus.BAD_REQUEST, code, detail);
    }
}
