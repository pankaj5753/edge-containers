package com.snnsportmed.edgeapp.exception;

import org.springframework.http.HttpStatus;

public class SessionExpiredException extends BaseException {

    public SessionExpiredException() {
        super(
                "Your login session has expired. Please sign in again.",
                HttpStatus.UNAUTHORIZED,
                "SESSION_EXPIRED",
                true,
                false);
    }
}
