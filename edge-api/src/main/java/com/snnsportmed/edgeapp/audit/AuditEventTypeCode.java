package com.snnsportmed.edgeapp.audit;

/**
 * Stable logical codes matching {@code event_type.event_type}. Surrogate numeric ids are resolved at runtime via
 * {@link com.snnsportmed.edgeapp.service.EventTypeIdResolver} (never hardcode {@code event_type.id} for file-upload
 * audits—IDs differ by environment and seed data).
 */
public enum AuditEventTypeCode {
    USER_AUTH_INITIATED,
    USER_AUTH_SUCCESS,
    USER_AUTH_FAILED,
    USER_AUTH_MFA_REQUIRED,
    USER_AUTH_MFA_CODE_SENT,
    USER_TOKEN_REFRESH_SUCCESS,
    USER_TOKEN_REFRESH_FAILED,
    FILE_UPLOAD_INITIATED,
    /** Chunked strategy: one chunk stored (1st and every 10th progress). */
    FILE_UPLOAD_CHUNK_RECEIVED,
    /** Chunked strategy: all chunks present on disk. */
    FILE_UPLOAD_ALL_CHUNKS_RECEIVED,
    /** Single-PUT local store finished; awaiting external transfer. */
    FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING,
    /** Single-PUT local store finished; no external transfer required. */
    FILE_UPLOAD_LOCAL_ONLY,
    FILE_UPLOAD_FAILED,
    /** Chunk stored but success milestone audit row failed to persist. */
    FILE_UPLOAD_CHUNK_AUDIT_FAILED,
    /** Final file stored (/complete or single PUT) but success audit row failed to persist. */
    FILE_UPLOAD_COMPLETE_AUDIT_FAILED,
    /** Scheduled local disk purge run completed (summary counters). */
    FILE_UPLOAD_LOCAL_PURGE_COMPLETED,
    /** Scheduled local disk purge run failed before or during execution. */
    FILE_UPLOAD_LOCAL_PURGE_FAILED,
    /** Cloud transfer worker completed a single-PUT upload to S3. */
    TRANSFER_COMPLETED,
    /** Cloud transfer worker failed and will retry. */
    TRANSFER_RETRY,
    /** Cloud transfer worker exhausted retries. */
    TRANSFER_FAILED,
    JWT_TOKEN_VALIDATION_FAILED,
    JWT_TOKEN_VALIDATION_SUCCESS,
    JWT_TOKEN_VALIDATION_SKIPPED;

    /** Same as DB {@code event_type} string (enum constant name). */
    public String code() {
        return name();
    }
}
