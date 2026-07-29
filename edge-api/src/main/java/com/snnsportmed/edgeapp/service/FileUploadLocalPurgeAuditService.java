package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.upload.FileUploadPurgeRunSummary;
import java.time.Instant;

/** Writes purge run outcomes to {@code local_audit_log}. */
public interface FileUploadLocalPurgeAuditService {

    void recordPurgeRunCompleted(FileUploadPurgeRunSummary summary, Instant cutoff, int retentionDays);

    void recordPurgeRunFailed(String detail);
}
