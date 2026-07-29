package com.snnsportmed.edgeapp.exception;

import org.springframework.http.HttpStatus;

public class AuthServiceUnavailableException extends BaseException {

    public static final String DEFAULT_MESSAGE = "Authentication service is temporarily unavailable.";

    public AuthServiceUnavailableException() {
        super(DEFAULT_MESSAGE, HttpStatus.SERVICE_UNAVAILABLE, "AUTH_SERVICE_UNAVAILABLE", true, true);
    }

    public AuthServiceUnavailableException(Throwable cause) {
        super(DEFAULT_MESSAGE, HttpStatus.SERVICE_UNAVAILABLE, "AUTH_SERVICE_UNAVAILABLE", true, true, cause);
    }

    public AuthServiceUnavailableException(String message) {
        super(message, HttpStatus.SERVICE_UNAVAILABLE, "AUTH_SERVICE_UNAVAILABLE", true, true);
    }

    public AuthServiceUnavailableException(String message, Throwable cause) {
        super(message, HttpStatus.SERVICE_UNAVAILABLE, "AUTH_SERVICE_UNAVAILABLE", true, true, cause);
    }
}
