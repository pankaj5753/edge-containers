package com.snnsportmed.edgeapp.exception;

import org.springframework.http.HttpStatus;

public class InvalidMetadataException extends BaseException {

    public InvalidMetadataException(String message) {
        super(message, HttpStatus.BAD_REQUEST, "INVALID_METADATA", false, false);
    }
}
