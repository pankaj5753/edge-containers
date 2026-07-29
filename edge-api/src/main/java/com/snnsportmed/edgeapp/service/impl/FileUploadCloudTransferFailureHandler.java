package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadTransferConstants;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.service.FileUploadCloudTransferAuditService;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Shared EDG-91 retry/failure handling for single-PUT and multipart cloud transfer workers. */
@Component
@RequiredArgsConstructor
public class FileUploadCloudTransferFailureHandler {

    private static final Logger log = LoggerFactory.getLogger(FileUploadCloudTransferFailureHandler.class);

    private final FileUploadCloudTransferPersistence cloudTransferPersistence;
    private final FileUploadCloudTransferAuditService cloudTransferAuditService;
    private final FileUploadCloudTransferRowSupport rowSupport;

    public void handleFailure(
            FileUpload row,
            Exception e,
            EdgeProperties.FileUploadTransferProperties transfer,
            String logPrefix) {
        String error = truncateError(e);
        int currentRetry = row.getRetrycount() == null ? 0 : row.getRetrycount();
        int nextRetry = currentRetry + 1;
        int maxFastRetries = transfer.getMaxRetries();
        int maxDeferredRetries = transfer.getDeferredRetryAttempts();
        int deferredIntervalHours = transfer.getDeferredRetryIntervalHours();

        if (FileUploadCloudTransferSupport.isTerminalFailure(nextRetry, maxFastRetries, maxDeferredRetries)) {
            String localPath = rowSupport.resolveLocalDisplayPath(row);
            cloudTransferPersistence.markFailed(row.getId());
            cloudTransferAuditService.recordTransferFailed(
                    row.getUploadid(), row.getFilename(), nextRetry, error, localPath);
            log.warn(
                    "{} transfer_failed_terminal upload_id={} retry_count={} max_fast_retries={} deferred_retry_attempts={} total_max_failures={} file_retained=true local_path={} action_required=\"{}\" detail={}",
                    logPrefix,
                    row.getUploadid(),
                    nextRetry,
                    maxFastRetries,
                    maxDeferredRetries,
                    FileUploadCloudTransferSupport.totalMaxFailures(maxFastRetries, maxDeferredRetries),
                    localPath,
                    FileUploadTransferConstants.TRANSFER_FAILED_ACTION_REQUIRED,
                    error);
        } else if (FileUploadCloudTransferSupport.isDeferredPhaseRetry(
                nextRetry, maxFastRetries, maxDeferredRetries)) {
            Instant nextRunTime =
                    FileUploadCloudTransferSupport.computeDeferredNextRunTime(
                            Instant.now(),
                            row.getNextruntime(),
                            nextRetry,
                            maxFastRetries,
                            deferredIntervalHours);
            cloudTransferPersistence.revertForRetry(row.getId(), nextRunTime);
            cloudTransferAuditService.recordTransferRetry(
                    row.getUploadid(), row.getFilename(), nextRetry, error);
            log.warn(
                    "{} transfer_retry_deferred upload_id={} retry_count={} next_run_time={} detail={}",
                    logPrefix,
                    row.getUploadid(),
                    nextRetry,
                    nextRunTime,
                    error);
        } else {
            cloudTransferPersistence.revertForRetry(row.getId(), null);
            cloudTransferAuditService.recordTransferRetry(
                    row.getUploadid(), row.getFilename(), nextRetry, error);
            log.warn(
                    "{} transfer_retry upload_id={} retry_count={} detail={}",
                    logPrefix,
                    row.getUploadid(),
                    nextRetry,
                    error);
        }
    }

    private static String truncateError(Exception e) {
        String message = e.getMessage();
        if (!StringUtils.hasText(message)) {
            message = e.getClass().getSimpleName();
        }
        return message.length() <= FileUploadTransferConstants.LAST_ERROR_MAX_LEN
                ? message
                : message.substring(0, FileUploadTransferConstants.LAST_ERROR_MAX_LEN);
    }
}
