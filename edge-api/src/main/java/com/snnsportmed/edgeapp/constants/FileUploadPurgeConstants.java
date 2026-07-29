package com.snnsportmed.edgeapp.constants;

import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import java.util.Set;

/** Configuration and logging for the local upload purge cron. */
public final class FileUploadPurgeConstants {

    /** Structured log prefix (e.g. CloudWatch filter {@code @message like /upload_purge:/}). */
    public static final String LOG_UPLOAD_PURGE = "upload_purge:";

    /** {@code local_audit_log.actor} for cron-driven purge events (no end user). */
    public static final String PURGE_AUDIT_ACTOR = "system";

    /** Statuses eligible for local disk purge (DB row status is not changed by purge). */
    public static final Set<String> PURGE_ELIGIBLE_STATUSES =
            Set.of(
                    FileUploadStatus.COMPLETED.asDb(),
                    FileUploadStatus.FAILED.asDb(),
                    FileUploadStatus.RECEIVING.asDb(),
                    FileUploadStatus.RECEIVED.asDb());

    private FileUploadPurgeConstants() {}
}
