package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.exception.InvalidMetadataException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;

/** Shared HTTP validation for upload endpoints (no I/O, no DB). */
final class FileUploadValidationSupport {

    private FileUploadValidationSupport() {}

    /**
     * Validates the {@code upload_id} path parameter.
     * <p>
     * 1. Rejects null, blank, or whitespace-only values.
     * 2. Rejects traversal segments ({@code ..}) and path separators.
     */
    static void validateUploadIdParam(String uploadId) {
        if (uploadId == null
                || uploadId.isBlank()
                || uploadId.contains("..")
                || uploadId.indexOf('/') >= 0
                || uploadId.indexOf('\\') >= 0) {
            throw new BaseException(
                    "Invalid upload_id", HttpStatus.BAD_REQUEST, "INVALID_UPLOAD_ID", true, false);
        }
    }

    /**
     * Builds a 409 response when the upload row status blocks receive or complete.
     * <p>
     * 1. Includes the attempted operation name and current DB status in the message.
     * 2. Sets {@code FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS} with the status as {@code uploadStatus}.
     */
    static BaseException fileStatusNotEligible(String operation, String status) {
        return new BaseException(
                "Upload is not eligible for " + operation + " (status=" + status + ")",
                HttpStatus.CONFLICT,
                FileUploadConstants.ERROR_CODE_FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS,
                true,
                false,
                status);
    }

    /**
     * Logs and returns 409 when chunk PUT is blocked because {@code POST /complete} is assembling.
     * Uses {@code retry=true} — temporary busy, not a terminal client error.
     */
    static BaseException rejectChunkReceiveWhenCompleteInProgress(
            Logger log, String logPrefix, String uploadId, String jwtUsernameLog) {
        FileUploadLogSupport.info(
                log,
                logPrefix,
                uploadId,
                FileUploadConstants.PHASE_RECEIVE_CHUNK,
                "complete_in_progress",
                "operation=chunk_receive",
                jwtUsernameLog);
        return new BaseException(
                FileUploadConstants.messageChunkBlockedByCompleteInProgress(),
                HttpStatus.CONFLICT,
                FileUploadConstants.ERROR_CODE_UPLOAD_RECEIVE_IN_PROGRESS,
                true,
                true);
    }

    /**
     * Logs a structured rejection and returns 409 for receive when row status is not eligible.
     * <p>
     * Does not publish failure events — status rejection is a client state error, not a corrupt upload.
     */
    static BaseException rejectReceiveStatusNotEligible(
            Logger log,
            String logPrefix,
            String uploadId,
            String operation,
            String status,
            String jwtUsernameLog) {
        FileUploadLogSupport.info(
                log,
                logPrefix,
                uploadId,
                null,
                "status_not_eligible",
                "status=" + status + " operation=" + operation,
                jwtUsernameLog);
        return fileStatusNotEligible(operation, status);
    }

    /**
     * Requires a non-empty Bearer token header (presence only; JWT validation is Spring Security).
     * <p>
     * 1. Reads {@code Authorization} and checks the {@code Bearer } prefix.
     * 2. Rejects when the token value after the prefix is blank.
     */
    static void validateBearerPresent(HttpServletRequest httpRequest) {
        String auth = httpRequest.getHeader(FileUploadConstants.AUTHORIZATION_HEADER);
        if (!StringUtils.hasText(auth) || !auth.startsWith(FileUploadConstants.BEARER_PREFIX)) {
            throw new InvalidMetadataException(FileUploadConstants.messageBearerTokenRequired());
        }
        String token = auth.substring(FileUploadConstants.BEARER_PREFIX.length()).trim();
        if (!StringUtils.hasText(token)) {
            throw new InvalidMetadataException(FileUploadConstants.messageBearerTokenRequired());
        }
    }
}
