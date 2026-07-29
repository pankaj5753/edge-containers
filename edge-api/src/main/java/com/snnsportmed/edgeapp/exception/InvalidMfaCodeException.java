package com.snnsportmed.edgeapp.exception;

import lombok.Getter;

/** Wrong MFA OTP; maps to HTTP 401 with {@code attempts_remaining}. */
@Getter
public class InvalidMfaCodeException extends RuntimeException {

    private final int attemptsRemaining;

    public InvalidMfaCodeException(int attemptsRemaining) {
        super("Incorrect verification code.");
        this.attemptsRemaining = attemptsRemaining;
    }
}
