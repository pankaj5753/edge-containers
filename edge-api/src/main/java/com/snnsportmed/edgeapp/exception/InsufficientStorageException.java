package com.snnsportmed.edgeapp.exception;

import org.springframework.http.HttpStatus;

public class InsufficientStorageException extends BaseException {
    public InsufficientStorageException(String message, Throwable ex) {
        super(message, HttpStatus.INSUFFICIENT_STORAGE, "INSUFFICIENT_STORAGE", ex);
    }

    public InsufficientStorageException(String message) {
        super(message, HttpStatus.INSUFFICIENT_STORAGE, "INSUFFICIENT_STORAGE");
    }
}
