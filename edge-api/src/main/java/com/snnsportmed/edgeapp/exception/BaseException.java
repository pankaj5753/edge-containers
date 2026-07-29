package com.snnsportmed.edgeapp.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class BaseException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;
    private final boolean authErrorBody;
    private final boolean retry;
    private final String uploadStatus;

    public BaseException(String message, HttpStatus status, String errorCode) {
        this(message, status, errorCode, false, true);
    }

    public BaseException(String message, HttpStatus status, String errorCode, Throwable cause) {
        this(message, status, errorCode, false, true, cause);
    }

    public BaseException(String message, HttpStatus status, String errorCode, boolean authErrorBody, boolean retry) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
        this.authErrorBody = authErrorBody;
        this.retry = retry;
        this.uploadStatus = null;
    }

    public BaseException(
            String message,
            HttpStatus status,
            String errorCode,
            boolean authErrorBody,
            boolean retry,
            String uploadStatus) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
        this.authErrorBody = authErrorBody;
        this.retry = retry;
        this.uploadStatus = uploadStatus;
    }

    public BaseException(String message, HttpStatus status, String errorCode, boolean authErrorBody, boolean retry,
                         Throwable cause) {
        this(message, status, errorCode, authErrorBody, retry, null, cause);
    }

    public BaseException(
            String message,
            HttpStatus status,
            String errorCode,
            boolean authErrorBody,
            boolean retry,
            String uploadStatus,
            Throwable cause) {
        super(message, cause);
        this.status = status;
        this.errorCode = errorCode;
        this.authErrorBody = authErrorBody;
        this.retry = retry;
        this.uploadStatus = uploadStatus;
    }
}
