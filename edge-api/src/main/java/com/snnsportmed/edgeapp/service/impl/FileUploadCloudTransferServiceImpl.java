package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.client.FileUploadPresignedUrlClient;
import com.snnsportmed.edgeapp.client.FileUploadS3PutClient;
import com.snnsportmed.edgeapp.client.PresignedUrlRequest;
import com.snnsportmed.edgeapp.client.PresignedUrlResponse;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadTransferConstants;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.exception.CloudTransferException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.FileUploadCloudTransferAuditService;
import com.snnsportmed.edgeapp.service.FileUploadCloudTransferService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class FileUploadCloudTransferServiceImpl implements FileUploadCloudTransferService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadCloudTransferServiceImpl.class);

    private final EdgeProperties edgeProperties;
    private final FileUploadRepository fileUploadRepository;
    private final FileUploadPresignedUrlClient presignedUrlClient;
    private final FileUploadS3PutClient s3PutClient;
    private final FileUploadCloudTransferAuditService cloudTransferAuditService;
    private final FileUploadCloudTransferPersistence cloudTransferPersistence;
    private final FileUploadCloudTransferRowSupport rowSupport;
    private final FileUploadCloudTransferFailureHandler failureHandler;

    /** Keyset page size for loading eligible rows; not a per-tick processing cap. */
    private static final int CANDIDATE_FETCH_PAGE_SIZE = 100;

    @Override
    public void runTransferPass() {
        EdgeProperties.FileUploadTransferProperties transfer =
                edgeProperties.getFileUploadProperties().getTransfer();
        if (!transfer.isEnabled()) {
            return;
        }
        FileUploadCloudTransferRowSupport.validateCloudConfiguration(
                edgeProperties.getFacilityId(), edgeProperties.getCloud().getBaseUrl());
        FileUploadCloudTransferSupport.validateTransferProperties(transfer);
        revertStaleClaims(transfer);

        long maxBytes = edgeProperties.getFileUploadProperties().getSingleThresholdBytes();
        int maxConcurrent = transfer.getMaxConcurrent();
        long startedAtNanos = System.nanoTime();
        int candidates = processAllEligible(maxBytes, transfer, maxConcurrent);
        long durationMs = (System.nanoTime() - startedAtNanos) / 1_000_000L;
        if (candidates == 0) {
            log.debug(
                    "{} run_idle duration_ms={}",
                    FileUploadTransferConstants.LOG_UPLOAD_TRANSFER,
                    durationMs);
            return;
        }

        log.info(
                "{} run_summary upload_count={} duration_ms={} max_concurrent={} max_bytes={}",
                FileUploadTransferConstants.LOG_UPLOAD_TRANSFER,
                candidates,
                durationMs,
                maxConcurrent,
                maxBytes);
    }

    private int processAllEligible(
            long maxBytes, EdgeProperties.FileUploadTransferProperties transfer, int maxConcurrent) {
        int totalCandidates = 0;
        long lastId = 0L;
        while (true) {
            List<FileUpload> page = loadCandidatePage(maxBytes, lastId);
            if (page.isEmpty()) {
                break;
            }
            if (totalCandidates == 0) {
                log.info(
                        "{} run_started max_concurrent={} max_bytes={}",
                        FileUploadTransferConstants.LOG_UPLOAD_TRANSFER,
                        maxConcurrent,
                        maxBytes);
            }
            totalCandidates += page.size();
            processCandidates(page, transfer, maxBytes, maxConcurrent);
            lastId = page.get(page.size() - 1).getId();
        }
        return totalCandidates;
    }

    private void processCandidates(
            List<FileUpload> candidates,
            EdgeProperties.FileUploadTransferProperties transfer,
            long maxBytes,
            int maxConcurrent) {
        Semaphore semaphore = new Semaphore(maxConcurrent);
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (FileUpload candidate : candidates) {
            try {
                semaphore.acquire();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            Long rowId = candidate.getId();
            futures.add(
                    CompletableFuture.runAsync(
                            () -> {
                                try {
                                    processOne(rowId, transfer, maxBytes);
                                } finally {
                                    semaphore.release();
                                }
                            }));
        }
        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
    }

    private List<FileUpload> loadCandidatePage(long maxBytes, long lastId) {
        return fileUploadRepository.findEligibleForSinglePutCloudTransfer(
                FileUploadStatus.TRANSFER_PENDING.asDb(),
                FileUploadStatus.EXTERNAL_UPLOAD_CLOUD,
                maxBytes,
                Instant.now(),
                lastId,
                PageRequest.of(0, CANDIDATE_FETCH_PAGE_SIZE));
    }

    private void revertStaleClaims(EdgeProperties.FileUploadTransferProperties transfer) {
        Instant staleBefore = Instant.now().minus(transfer.getStaleClaimMinutes(), ChronoUnit.MINUTES);
        int reverted = cloudTransferPersistence.revertStaleClaims(staleBefore);
        if (reverted > 0) {
            log.warn(
                    "{} stale_claims_reverted count={} stale_claim_minutes={}",
                    FileUploadTransferConstants.LOG_UPLOAD_TRANSFER,
                    reverted,
                    transfer.getStaleClaimMinutes());
        }
    }

    void processOne(Long rowId, EdgeProperties.FileUploadTransferProperties transfer, long maxBytes) {
        if (!cloudTransferPersistence.claimRow(rowId)) {
            return;
        }
        FileUpload row =
                fileUploadRepository
                        .findById(rowId)
                        .orElseThrow(() -> new IllegalStateException("Missing file_uploads row id=" + rowId));

        String uploadId = row.getUploadid();
        try {
            Path localFile = rowSupport.resolveLocalFile(row);
            long fileSize = Files.size(localFile);
            if (row.getFilesizebytes() != null && fileSize != row.getFilesizebytes()) {
                throw CloudTransferException.localFile(
                        "size mismatch disk=" + fileSize + " expected=" + row.getFilesizebytes());
            }
            if (fileSize > maxBytes) {
                throw CloudTransferException.localFile("file_size_bytes=" + fileSize + " exceeds single PUT limit");
            }

            String bucket = rowSupport.resolveBucket(row);
            String fileKey = rowSupport.buildFileKey(row);
            PresignedUrlRequest presignRequest = rowSupport.buildPresignedUrlRequest(row, bucket, fileKey, fileSize);
            PresignedUrlResponse presigned = presignedUrlClient.requestPresignedUrl(presignRequest);
            String uploadType =
                    presigned.uploadType() == null ? "" : presigned.uploadType().trim().toLowerCase(Locale.ROOT);
            if (!FileUploadTransferConstants.UPLOAD_TYPE_SINGLE.equals(uploadType)) {
                throw CloudTransferException.unexpectedUploadTypeForSingle(presigned.uploadType());
            }

            String etag =
                    s3PutClient.putObject(presigned.presignedUrl(), localFile, presignRequest.contentType(), fileSize);
            String s3Key =
                    StringUtils.hasText(presigned.s3Key()) ? presigned.s3Key().trim() : fileKey;
            cloudTransferPersistence.completeRow(rowId, s3Key);
            cloudTransferAuditService.recordTransferCompleted(uploadId, row.getFilename(), s3Key, etag);
            log.info(
                    "{} transfer_ok upload_id={} s3_key={}",
                    FileUploadTransferConstants.LOG_UPLOAD_TRANSFER,
                    uploadId,
                    s3Key);
        } catch (Exception e) {
            failureHandler.handleFailure(row, e, transfer, FileUploadTransferConstants.LOG_UPLOAD_TRANSFER);
        }
    }
}
