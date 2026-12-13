package com.findparty.api.exception;

import org.springframework.http.HttpStatus;

public class ForbiddenActionException extends ApiException {

    public ForbiddenActionException(String detail) {
        super(HttpStatus.FORBIDDEN, "forbidden", detail);
    }

    public ForbiddenActionException(String code, String detail) {
        super(HttpStatus.FORBIDDEN, code, detail);
    }
}
