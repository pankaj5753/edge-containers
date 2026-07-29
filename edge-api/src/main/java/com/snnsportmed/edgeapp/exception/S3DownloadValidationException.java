package com.snnsportmed.edgeapp.exception;

import org.springframework.http.HttpStatus;

/**
 * Presigned download rejected by configured allowlists (domain or file extension).
 */
public class S3DownloadValidationException extends BaseException {

    public static S3DownloadValidationException domainNotAllowed() {
        return new S3DownloadValidationException(
                "Presigned URL domain is not allowed",
                HttpStatus.FORBIDDEN,
                "S3_DOMAIN_NOT_ALLOWED");
    }

    public static S3DownloadValidationException extensionNotAllowed() {
        return new S3DownloadValidationException(
                "Unsupported file extension",
                HttpStatus.BAD_REQUEST,
                "S3_UNSUPPORTED_EXTENSION");
    }

    public static S3DownloadValidationException bucketNotAllowed(String bucket, String region) {
        return new S3DownloadValidationException(
                "Bucket '" + bucket + "' or region '" + region + "' is not on the allowlist.",
                HttpStatus.FORBIDDEN,
                "BUCKET_NOT_ALLOWED");
    }

    public static S3DownloadValidationException unsupportedFileType(String extension) {
        return new S3DownloadValidationException(
                "Extension '" + extension + "' is not in the allowed download list.",
                HttpStatus.BAD_REQUEST,
                "UNSUPPORTED_FILE_TYPE");
    }

    private S3DownloadValidationException(String message, HttpStatus status, String errorCode) {
        super(message, status, errorCode);
    }
}
