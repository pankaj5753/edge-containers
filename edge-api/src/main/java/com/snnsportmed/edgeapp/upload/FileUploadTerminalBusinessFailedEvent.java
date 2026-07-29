package com.snnsportmed.edgeapp.upload;

import com.snnsportmed.edgeapp.enums.FileUploadFailurePhase;

/**
 * Published when single PUT or {@code POST /complete} fails terminally (corrupt assembly / metadata).
 *
 * <p>Handled synchronously on {@code AFTER_ROLLBACK} so {@code status = failed} and audit commit before HTTP 4xx.
 */
public record FileUploadTerminalBusinessFailedEvent(
        String uploadId,
        String errorCode,
        String errorDetail,
        String auditActor,
        String sourceIp,
        String filename,
        Long fileSizeBytes,
        FileUploadFailurePhase phase) {}
