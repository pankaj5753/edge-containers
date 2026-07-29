package com.snnsportmed.edgeapp.scheduler;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadTransferConstants;
import com.snnsportmed.edgeapp.service.FileUploadMultipartCloudTransferService;
import com.snnsportmed.edgeapp.service.impl.FileUploadCloudTransferSupport;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Scheduled trigger for multipart cloud transfer worker (files &gt; single-PUT threshold). */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "edge.fileuploadproperties.transfer",
        name = "enabled",
        havingValue = "true")
public class FileUploadMultipartCloudTransferScheduler {

    private static final Logger log = LoggerFactory.getLogger(FileUploadMultipartCloudTransferScheduler.class);

    private final FileUploadMultipartCloudTransferService fileUploadMultipartCloudTransferService;
    private final EdgeProperties edgeProperties;

    @PostConstruct
    void logTransferSchedule() {
        EdgeProperties.FileUploadTransferProperties transfer =
                edgeProperties.getFileUploadProperties().getTransfer();
        log.info(
                "{} schedule interval_seconds={} max_concurrent={} max_retries={} deferred_retry_attempts={} deferred_retry_interval_hours={} total_max_failures={} stale_claim_minutes={}",
                FileUploadTransferConstants.LOG_UPLOAD_TRANSFER_MULTIPART,
                transfer.getMultipartIntervalSeconds(),
                transfer.getMaxConcurrent(),
                transfer.getMaxRetries(),
                transfer.getDeferredRetryAttempts(),
                transfer.getDeferredRetryIntervalHours(),
                FileUploadCloudTransferSupport.totalMaxFailures(
                        transfer.getMaxRetries(), transfer.getDeferredRetryAttempts()),
                transfer.getStaleClaimMinutes());
        FileUploadCloudTransferSupport.validateTransferProperties(transfer);
    }

    @Scheduled(fixedDelayString = "${edge.fileuploadproperties.transfer.multipart-interval-seconds}000")
    public void transferPendingLargeUploads() {
        try {
            fileUploadMultipartCloudTransferService.runTransferPass();
        } catch (Exception e) {
            log.error(
                    "{} scheduled_run_failed detail={}",
                    FileUploadTransferConstants.LOG_UPLOAD_TRANSFER_MULTIPART,
                    e.getMessage(),
                    e);
        }
    }
}
