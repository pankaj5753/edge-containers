package com.snnsportmed.edgeapp.upload;

import com.snnsportmed.edgeapp.enums.FileUploadFailurePhase;

/**
 * Event published when file receive fails terminally.
 *
 * <p>Handled after the outer receive transaction rolls back (single-PUT) or directly by chunked receive
 * for errors that don't run inside a surrounding transaction.
 */
public record FileUploadReceiveFailedEvent(
        String uploadId,
        String errorCode,
        String errorDetail,
        String auditActor,
        String sourceIp,
        String filename,
        Long fileSizeBytes,
        FileUploadFailurePhase phase) {}
