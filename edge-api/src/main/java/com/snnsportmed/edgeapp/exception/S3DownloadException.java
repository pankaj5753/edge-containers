package com.snnsportmed.edgeapp.exception;

import org.springframework.http.HttpStatus;

public class S3DownloadException extends BaseException {

    public static S3DownloadException objectNotFound(String filePath) {
        return new S3DownloadException(
                "Object '" + filePath + "' does not exist in bucket.",
                HttpStatus.NOT_FOUND,
                "OBJECT_NOT_FOUND");
    }

    public static S3DownloadException presignFailed(String detail) {
        return new S3DownloadException(
                "Failed to obtain presigned download URL",
                HttpStatus.BAD_GATEWAY,
                "DOWNLOAD_PRESIGN_FAILED");
    }

    public static S3DownloadException objectMetadataProbeFailed(String detail) {
        return new S3DownloadException(
                "Failed to read object metadata from S3",
                HttpStatus.BAD_GATEWAY,
                "DOWNLOAD_METADATA_PROBE_FAILED");
    }

    public S3DownloadException(String message, HttpStatus status, String errorCode) {
        super(message, status, errorCode);
    }

    public S3DownloadException(String message, HttpStatus status, String errorCode, Throwable cause) {
        super(message, status, errorCode, cause);
    }
}
