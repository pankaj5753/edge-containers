package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class FileUploadCloudTransferPersistence {

    private final FileUploadRepository fileUploadRepository;

    /** Reclaims stale claims and resets {@code retry_count} for a full retry budget. */
    @Transactional
    public int revertStaleClaims(Instant staleBefore) {
        return fileUploadRepository.revertStaleCloudTransferClaims(
                FileUploadStatus.TRANSFER_INPROGRESS.asDb(),
                FileUploadStatus.TRANSFER_PENDING.asDb(),
                staleBefore);
    }

    @Transactional
    public boolean claimRow(Long rowId) {
        int updated =
                fileUploadRepository.claimForCloudTransfer(
                        rowId,
                        FileUploadStatus.TRANSFER_PENDING.asDb(),
                        FileUploadStatus.TRANSFER_INPROGRESS.asDb(),
                        Instant.now());
        return updated > 0;
    }

    @Transactional
    public void completeRow(Long rowId, String s3Key) {
        int updated =
                fileUploadRepository.markCloudTransferCompleted(
                        rowId,
                        FileUploadStatus.TRANSFER_INPROGRESS.asDb(),
                        FileUploadStatus.COMPLETED.asDb(),
                        s3Key,
                        Instant.now());
        if (updated == 0) {
            throw new IllegalStateException("Failed to mark cloud transfer completed for id=" + rowId);
        }
    }

    @Transactional
    public void revertForRetry(Long rowId, Instant nextRunTime) {
        fileUploadRepository.revertCloudTransferForRetry(
                rowId,
                FileUploadStatus.TRANSFER_INPROGRESS.asDb(),
                FileUploadStatus.TRANSFER_PENDING.asDb(),
                nextRunTime);
    }

    @Transactional
    public void markFailed(Long rowId) {
        fileUploadRepository.markCloudTransferFailed(
                rowId,
                FileUploadStatus.TRANSFER_INPROGRESS.asDb(),
                FileUploadStatus.FAILED.asDb());
    }
}
