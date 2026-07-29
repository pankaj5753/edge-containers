package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.upload.FileUploadPurgeRunSummary;

/** Purges aged local upload files and chunk data from disk; marks successful rows with {@code local_disk_purged_at}. */
public interface FileUploadLocalPurgeService {

    /**
     * Runs one purge pass: selects eligible rows, deletes on-disk artifacts per batch, emits a summary log.
     *
     * @return aggregated counters for the run
     */
    FileUploadPurgeRunSummary runPurge();

    /** Persists {@link com.snnsportmed.edgeapp.audit.AuditEventTypeCode#FILE_UPLOAD_LOCAL_PURGE_FAILED} when the scheduled run aborts. */
    void recordPurgeRunFailed(String detail);
}
