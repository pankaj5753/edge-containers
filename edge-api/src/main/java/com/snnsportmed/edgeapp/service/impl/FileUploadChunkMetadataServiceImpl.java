package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.FileUploadChunkMetadataService;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * DB progress and ChunkFullRedo for chunked receive.
 * <p>
 * After each chunk PUT, {@link #afterChunkStored} reconciles {@code received_chunks} and status
 * against chunk files on disk under a pessimistic row lock (hybrid: atomic +1 then disk truth).
 */
@Service
@RequiredArgsConstructor
public class FileUploadChunkMetadataServiceImpl implements FileUploadChunkMetadataService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadChunkMetadataServiceImpl.class);

    private final FileUploadRepository fileUploadRepository;

    /**
     * Prepares the upload row before storing a chunk.
     * 1. Locks the upload row for update.
     * 2. When status is {@code received}, runs <b>ChunkFullRedo</b>: the tablet is starting a fresh
     *    chunk upload, so delete all existing chunk files on disk and reset progress to {@code initiated}.
     * 3. Returns the locked row ready for chunk I/O.
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void prepareForChunkReceive(String uploadId, Path receiveDir) {
        FileUpload row = loadForUpdate(uploadId);
        if (FileUploadStatus.isChunkFullRedoStatus(row.getStatus())) {
            applyChunkFullRedoReset(row, uploadId, receiveDir);
            fileUploadRepository.save(row);
        }
    }

    /**
     * Updates DB progress after chunk bytes are on disk.
     * 1. Locks the upload row for update.
     * 2. Atomically increments {@code received_chunks} when this chunk was new (not a rewrite).
     * 3. Scans disk for {@code chunk_1..chunk_N}; sets count from disk and {@code received} only when none missing.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public FileUpload afterChunkStored(String uploadId, Path receiveDir, boolean chunkExistedBefore) {
        FileUpload row = loadForUpdate(uploadId);

        Integer tc = row.getTotalchunks();
        if (tc == null || tc <= 0) {
            throw new BaseException(
                    "Upload has no total_chunks",
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_INVALID_CHUNK_NUMBER,
                    true,
                    false);
        }
        int totalChunks = tc;
        int dbCountBefore = row.getReceivedchunks() == null ? 0 : row.getReceivedchunks();

        log.debug(
                "{} upload_id={} phase={} step=reconcile_started rewrite={} db_count_before={} total_chunks={}",
                FileUploadConstants.LOG_CHUNK_METADATA,
                uploadId,
                FileUploadConstants.PHASE_CHUNK_PROGRESS,
                chunkExistedBefore,
                dbCountBefore,
                totalChunks);

        if (!chunkExistedBefore) {
            fileUploadRepository.incrementReceivedChunksIfBelowTotal(
                    uploadId, FileUploadStatus.RECEIVING.asDb(), Instant.now());
        }

        row = loadByUploadId(uploadId);
        int dbCountAfterIncrement = row.getReceivedchunks() == null ? 0 : row.getReceivedchunks();

        long scanStartNanos = System.nanoTime();
        List<Integer> missing;
        try {
            missing = FileUploadStorageSupport.findMissingChunkNumbers(receiveDir, totalChunks);
        } catch (IOException e) {
            log.error(
                    "{} upload_id={} phase={} step=disk_scan_error receive_dir={} total_chunks={} detail={}",
                    FileUploadConstants.LOG_CHUNK_METADATA,
                    uploadId,
                    FileUploadConstants.PHASE_CHUNK_PROGRESS,
                    receiveDir,
                    totalChunks,
                    e.getMessage(),
                    e);
            throw new BaseException(
                    "Failed to verify chunks on disk: " + e.getMessage(),
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "UPLOAD_CHUNK_VERIFY_ERROR",
                    false,
                    false,
                    e);
        }
        long scanMs = (System.nanoTime() - scanStartNanos) / 1_000_000L;

        if (scanMs > FileUploadConstants.CHUNK_DISK_SCAN_SLOW_WARN_THRESHOLD_MS) {
            log.warn(
                    "{} upload_id={} phase={} step=disk_scan_slow scan_ms={} threshold_ms={} total_chunks={}"
                            + " receive_dir={}",
                    FileUploadConstants.LOG_CHUNK_METADATA,
                    uploadId,
                    FileUploadConstants.PHASE_CHUNK_PROGRESS,
                    scanMs,
                    FileUploadConstants.CHUNK_DISK_SCAN_SLOW_WARN_THRESHOLD_MS,
                    totalChunks,
                    receiveDir);
        }

        int diskCount = totalChunks - missing.size();
        int missingCount = missing.size();

        if (dbCountAfterIncrement > diskCount) {
            log.warn(
                    "{} upload_id={} phase={} step=count_reconcile_down db_count_after_increment={} disk_count={}"
                            + " missing_count={} total_chunks={} rewrite={}",
                    FileUploadConstants.LOG_CHUNK_METADATA,
                    uploadId,
                    FileUploadConstants.PHASE_CHUNK_PROGRESS,
                    dbCountAfterIncrement,
                    diskCount,
                    missingCount,
                    totalChunks,
                    chunkExistedBefore);
        }

        row.setReceivedchunks(diskCount);
        String newStatus =
                missing.isEmpty() ? FileUploadStatus.RECEIVED.asDb() : FileUploadStatus.RECEIVING.asDb();
        row.setStatus(newStatus);

        FileUploadLifecycleTiming timing = new FileUploadLifecycleTiming().scanMs(scanMs);
        FileUploadLogSupport.infoWithTiming(
                log,
                FileUploadConstants.LOG_CHUNK_METADATA,
                uploadId,
                FileUploadConstants.PHASE_CHUNK_PROGRESS,
                FileUploadConstants.STEP_CHUNK_PROGRESS_UPDATED,
                "chunk="
                        + FileUploadLogSupport.chunkProgress(diskCount, totalChunks)
                        + " rewrite="
                        + chunkExistedBefore
                        + " db_count_before="
                        + dbCountBefore
                        + " db_count_after_increment="
                        + dbCountAfterIncrement
                        + " missing_count="
                        + missingCount
                        + " status="
                        + newStatus,
                timing,
                null);

        return fileUploadRepository.save(row);
    }

    /**
     * ChunkFullRedo disk + DB reset: sweep all chunk/temp files, then clear chunk counters and status
     * so the next chunk PUT is treated as a new upload.
     */
    private void applyChunkFullRedoReset(FileUpload row, String uploadId, Path receiveDir) {
        FileUploadStorageSupport.sweepChunkArtifactsForRedo(receiveDir, uploadId);
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setReceivedchunks(0);
        row.setReceivedat(null);
        row.setCompletedat(null);
        row.setRetrycount(0);
    }

    private FileUpload loadForUpdate(String uploadId) {
        return fileUploadRepository
                .findByUploadidForUpdate(uploadId)
                .orElseThrow(
                        () ->
                                new BaseException(
                                        "Unknown upload_id",
                                        HttpStatus.NOT_FOUND,
                                        FileUploadConstants.ERROR_CODE_UPLOAD_NOT_FOUND,
                                        true,
                                        false));
    }

    private FileUpload loadByUploadId(String uploadId) {
        return fileUploadRepository
                .findByUploadid(uploadId)
                .orElseThrow(
                        () ->
                                new BaseException(
                                        "Unknown upload_id",
                                        HttpStatus.NOT_FOUND,
                                        FileUploadConstants.ERROR_CODE_UPLOAD_NOT_FOUND,
                                        true,
                                        false));
    }
}
