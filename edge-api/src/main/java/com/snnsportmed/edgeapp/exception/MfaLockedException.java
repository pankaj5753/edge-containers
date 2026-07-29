package com.snnsportmed.edgeapp.exception;

import org.springframework.http.HttpStatus;

public class MfaLockedException extends BaseException {

    public MfaLockedException() {
        super("Too many failed attempts. Please sign in again.", HttpStatus.LOCKED, "MFA_LOCKED", true, false);
    }
}
