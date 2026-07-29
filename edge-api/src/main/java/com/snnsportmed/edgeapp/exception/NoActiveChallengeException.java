package com.snnsportmed.edgeapp.exception;

import org.springframework.http.HttpStatus;

public class NoActiveChallengeException extends BaseException {

    public NoActiveChallengeException() {
        super(
                "No MFA challenge has been initiated for this method. Send without resend flag first.",
                HttpStatus.BAD_REQUEST,
                "NO_ACTIVE_CHALLENGE",
                true,
                false);
    }
}
