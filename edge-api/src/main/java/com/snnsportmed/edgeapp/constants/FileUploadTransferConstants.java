package com.snnsportmed.edgeapp.constants;

/** Configuration and logging for the cloud transfer scheduler. */
public final class FileUploadTransferConstants {

    /** Structured log prefix (e.g. CloudWatch filter {@code @message like /upload_transfer:/}). */
    public static final String LOG_UPLOAD_TRANSFER = "upload_transfer:";

    /** Structured log prefix for multipart cloud transfer worker. */
    public static final String LOG_UPLOAD_TRANSFER_MULTIPART = "upload_transfer_multipart:";

    /** {@code local_audit_log.actor} for cron-driven transfer events (no end user). */
    public static final String TRANSFER_AUDIT_ACTOR = "system";

    public static final String UPLOAD_TYPE_SINGLE = "single";

    public static final String UPLOAD_TYPE_MULTIPART = "multipart";

    public static final int LAST_ERROR_MAX_LEN = 512;

    /** Terminal failure audit/log: local file is kept on edge disk for manual recovery. */
    public static final String TRANSFER_FAILED_FILE_RETAINED = "true";

    /** Terminal failure audit/log: operator guidance when cloud transfer is exhausted. */
    public static final String TRANSFER_FAILED_ACTION_REQUIRED =
            "Manual intervention or wait for connectivity to resume";

    private FileUploadTransferConstants() {}
}
