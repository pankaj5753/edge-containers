package com.snnsportmed.edgeapp.service;

/** Persists cloud transfer audit rows for the worker. */
public interface FileUploadCloudTransferAuditService {

    void recordTransferCompleted(String uploadId, String filename, String s3Key, String etag);

    void recordTransferRetry(String uploadId, String filename, int retryCount, String error);

    void recordTransferFailed(
            String uploadId, String filename, int retryCount, String error, String localPath);
}
