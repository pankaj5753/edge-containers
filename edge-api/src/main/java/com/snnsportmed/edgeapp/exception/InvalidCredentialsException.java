package com.snnsportmed.edgeapp.exception;

import org.springframework.http.HttpStatus;

public class InvalidCredentialsException extends BaseException {
    public InvalidCredentialsException() {
        super("Username or password is incorrect.", HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", true, true);
    }
}