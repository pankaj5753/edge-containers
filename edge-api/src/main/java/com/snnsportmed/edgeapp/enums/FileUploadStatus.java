package com.snnsportmed.edgeapp.enums;

import java.util.Locale;
import java.util.Set;

/**
 * Single column {@code file_uploads.status}: lowercase wire values
 * (e.g. {@code initiated}, {@code received}, {@code transfer_inprogress}).
 */
public enum FileUploadStatus {
    INITIATED,
    RECEIVING,
    RECEIVED,
    /** Legacy wire value; prefer {@link #TRANSFER_INPROGRESS} for new rows. */
    UPLOADING_TO_CLOUD,
    COMPLETED,
    /** Terminal upload — no further receive/complete on this {@code upload_id}. */
    FAILED,
    LOCAL_ONLY,
    TRANSFER_PENDING,
    TRANSFER_INPROGRESS;

    /** Value stored in DB / JSON (e.g. {@code transfer_inprogress}). */
    public String asDb() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Same as {@link #asDb()} (legacy name). */
    public String getValue() {
        return asDb();
    }

    /** {@code external_upload_required} value for paths that stay on edge disk only. */
    public static final int EXTERNAL_UPLOAD_LOCAL_ONLY = 0;

    /** {@code external_upload_required} value for cloud S3 transfer. */
    public static final int EXTERNAL_UPLOAD_CLOUD = 1;

    /** {@code external_upload_required} value for PACS transfer (CCU non-log uploads). */
    public static final int EXTERNAL_UPLOAD_PACS = 2;

    private static final Set<String> STATUSES_NOT_ELIGIBLE_TO_PROCESS =
            Set.of(
                    COMPLETED.asDb(),
                    TRANSFER_INPROGRESS.asDb(),
                    TRANSFER_PENDING.asDb(),
                    FAILED.asDb(),
                    LOCAL_ONLY.asDb());

    /** True when classification stored {@link #EXTERNAL_UPLOAD_LOCAL_ONLY} on the row. */
    public static boolean isLocalOnlyDestination(Integer externalUploadRequired) {
        return externalUploadRequired != null
                && externalUploadRequired == EXTERNAL_UPLOAD_LOCAL_ONLY;
    }

    /** Status after a successful single-PUT store. */
    public static String statusAfterSinglePutStored(Integer externalUploadRequired) {
        return isLocalOnlyDestination(externalUploadRequired)
                ? LOCAL_ONLY.asDb()
                : TRANSFER_PENDING.asDb();
    }

    /**
     * Statuses that block single-PUT receive, chunk receive, and complete (409).
     *
     * <p>Includes terminal and post-store states: {@code completed}, {@code transfer_inprogress},
     * {@code transfer_pending}, {@code failed} (including terminal complete failures), {@code local_only}.
     */
    public static boolean isFileStatusNotEligibleToProcess(String status) {
        return status != null && STATUSES_NOT_ELIGIBLE_TO_PROCESS.contains(status);
    }

    /** True when a single-PUT body may be stored ({@code upload_strategy = single}, status {@code initiated}). */
    public static boolean isSinglePutReceiveEligible(String status) {
        return INITIATED.asDb().equals(status);
    }

    /** True when a chunk PUT may be stored ({@code initiated}, {@code receiving}, or {@code received}). */
    public static boolean isChunkReceiveEligible(String status) {
        return INITIATED.asDb().equals(status)
                || RECEIVING.asDb().equals(status)
                || RECEIVED.asDb().equals(status);
    }

    /**
     * True when a chunked upload would have run ChunkFullRedo reset before receive.
     *
     * <p>Applies when status is {@code received}. ChunkFullRedo is not wired in production; kept for
     * documentation and if full redo is re-enabled later.
     */
    public static boolean isChunkFullRedoStatus(String status) {
        return RECEIVED.asDb().equals(status);
    }
}
