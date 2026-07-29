package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.dto.response.FileUploadCompleteResponse;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.enums.FileUploadStrategy;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.exception.FileUploadChunksMissingException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.security.JwtUsernameExtractor;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.service.FileUploadCompleteService;
import com.snnsportmed.edgeapp.service.UploadInFlightRegistry;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import com.snnsportmed.edgeapp.enums.FileUploadFailurePhase;
import com.snnsportmed.edgeapp.upload.FileUploadTerminalBusinessFailedEvent;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

/**
 * Chunked upload {@code /complete}: combines chunk files into the final asset and updates the DB.
 * <p>
 * <b>Why two steps on disk?</b> File I/O and the database commit are separate. We must not delete
 * chunk files until the DB row and audit are safely committed — otherwise a failed request could
 * leave the tablet with missing chunks and no way to retry.
 * <ul>
 *   <li><b>Phase A</b> — assemble, verify, save status, audit — all inside one DB transaction.
 *       Chunks stay on disk throughout Phase A.</li>
 *   <li><b>Phase B</b> — after commit, delete every {@code chunk_*} and {@code *.part} in the folder
 *       (final file only remains). Runs synchronously before returning HTTP 200.</li>
 * </ul>
 * If Phase A fails after the final file was written but the transaction rolls back, we remove that
 * stale final file and keep all chunks so {@code /complete} can be retried (see
 * {@link FileUploadStorageSupport#cleanupPhaseACompleteFailure}).
 * <p>
 * Terminal business errors (size/hash/name/metadata mismatch) publish
 * {@link FileUploadTerminalBusinessFailedEvent} and throw with {@code retry=false}; {@code status=failed}
 * is persisted after rollback via {@link com.snnsportmed.edgeapp.upload.FileUploadTerminalBusinessFailureListener}.
 * {@link FileUploadChunksMissingException} downgrades to {@code receiving} with {@code noRollbackFor}; HTTP 409 when
 * prior status was {@code receiving}, HTTP 400 when prior status was {@code received}.
 */
@Service
@RequiredArgsConstructor
public class FileUploadCompleteServiceImpl implements FileUploadCompleteService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadCompleteServiceImpl.class);

    private final EdgeProperties edgeProperties;
    private final FileUploadRepository fileUploadRepository;
    private final AuditLogService auditLogService;
    private final EventTypeIdResolver eventTypeIdResolver;
    private final FileUploadSuccessAuditFailureSupport fileUploadSuccessAuditFailureSupport;
    private final ApplicationEventPublisher eventPublisher;
    private final UploadInFlightRegistry uploadInFlightRegistry;

    /**
     * Entry point for chunked complete; serializes concurrent requests per {@code upload_id}.
     * <p>
     * 1. Validates {@code upload_id} and Bearer token.
     * 2. Rejects with 409 when another complete is already in flight for this upload.
     * 3. Returns 409 {@code COMPLETE_REQUIRES_RECEIVED} when status is {@code initiated}.
     * 4. When status is {@code receiving} or {@code received}, scans disk for missing chunks; on gaps reconciles
     *    {@code receivedchunks}, sets {@code receiving}, and throws {@code CHUNKS_MISSING} (409 when prior status
     *    was {@code receiving}, 400 when prior status was {@code received}; committed via {@code noRollbackFor}).
     * 5. When status is {@code receiving} and all chunks are on disk, proceeds with assembly (disk is source of truth).
     * 6. Delegates to the transactional assemble logic and always releases the in-memory lock.
     */
    @Override
    @Transactional(rollbackFor = Exception.class, noRollbackFor = FileUploadChunksMissingException.class)
    @NonNull
    public FileUploadCompleteResponse completeUpload(String uploadId, HttpServletRequest request) {
        FileUploadValidationSupport.validateUploadIdParam(uploadId);
        FileUploadValidationSupport.validateBearerPresent(request);

        String jwtUsernameLog =
                FileUploadConstants.jwtUsernameForLog(
                        JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse(null));

        Object inFlightLock = uploadInFlightRegistry.tryAcquireComplete(uploadId).orElse(null);
        if (inFlightLock == null) {
            FileUploadLogSupport.info(
                    log,
                    FileUploadConstants.LOG_COMPLETE_UPLOAD,
                    uploadId,
                    FileUploadConstants.PHASE_COMPLETE,
                    "complete_in_progress",
                    "error_code=" + FileUploadConstants.ERROR_CODE_UPLOAD_RECEIVE_IN_PROGRESS,
                    jwtUsernameLog);
            throw new BaseException(
                    "Another complete is in progress for this upload_id",
                    HttpStatus.CONFLICT,
                    FileUploadConstants.ERROR_CODE_UPLOAD_RECEIVE_IN_PROGRESS,
                    true,
                    false);
        }
        try {
            return completeUploadInTransaction(uploadId, request);
        } finally {
            uploadInFlightRegistry.releaseComplete(uploadId, inFlightLock);
        }
    }

    /**
     * Phase A body: validate, assemble chunks into the final file, verify, save row, write audit.
     * <p>
     * Chunk files are intentionally <em>not</em> deleted here. Phase B ({@link #runPhaseBChunkCleanup})
     * runs only after the transaction commits successfully.
     */
    private FileUploadCompleteResponse completeUploadInTransaction(String uploadId, HttpServletRequest request) {
        String jwtUsernameLog =
                FileUploadConstants.jwtUsernameForLog(
                        JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse(null));

        FileUpload row = fileUploadRepository
                .findByUploadidForUpdate(uploadId)
                .orElseThrow(
                        () ->
                                new BaseException(
                                        FileUploadConstants.messageUploadNotFound(),
                                        HttpStatus.NOT_FOUND,
                                        FileUploadConstants.ERROR_CODE_UPLOAD_NOT_FOUND,
                                        true,
                                        false));

        if (!FileUploadStrategy.CHUNKED.name().equalsIgnoreCase(row.getUploadstrategy())) {
            throw new BaseException(
                    "This upload is not chunked-strategy",
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_STRATEGY_NOT_CHUNKED,
                    true,
                    false);
        }

        String st = row.getStatus();
        int dbReceivedBefore = row.getReceivedchunks() == null ? 0 : row.getReceivedchunks();
        int totalChunksDeclared = row.getTotalchunks() == null ? 0 : row.getTotalchunks();
        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_COMPLETE_UPLOAD,
                uploadId,
                FileUploadConstants.PHASE_COMPLETE,
                FileUploadConstants.STEP_COMPLETE_STARTED,
                "status="
                        + st
                        + " db_received="
                        + dbReceivedBefore
                        + " total_chunks="
                        + totalChunksDeclared,
                jwtUsernameLog);

        if (FileUploadStatus.TRANSFER_PENDING.asDb().equals(st) || FileUploadStatus.LOCAL_ONLY.asDb().equals(st)) {
            FileUploadLogSupport.info(
                    log,
                    FileUploadConstants.LOG_COMPLETE_UPLOAD,
                    uploadId,
                    FileUploadConstants.PHASE_COMPLETE,
                    "complete_idempotent",
                    "status=" + st,
                    jwtUsernameLog);
            return buildIdempotentResponse(uploadId, row);
        }

        if (FileUploadStatus.INITIATED.asDb().equals(st)) {
            log.info(
                    "{} complete_requires_received upload_id={} status={} error_code={} jwt_username={}",
                    FileUploadConstants.LOG_COMPLETE_UPLOAD,
                    uploadId,
                    st,
                    FileUploadConstants.ERROR_CODE_COMPLETE_REQUIRES_RECEIVED,
                    jwtUsernameLog);
            throw new BaseException(
                    FileUploadConstants.messageCompleteRequiresReceived(st),
                    HttpStatus.CONFLICT,
                    FileUploadConstants.ERROR_CODE_COMPLETE_REQUIRES_RECEIVED,
                    true,
                    true);
        }

        if (FileUploadStatus.isFileStatusNotEligibleToProcess(st)) {
            throw FileUploadValidationSupport.fileStatusNotEligible("complete", st);
        }

        int totalChunks = row.getTotalchunks() == null ? 0 : row.getTotalchunks();
        if (totalChunks <= 0) {
            throwTerminalCompleteFailure(
                    row,
                    uploadId,
                    request,
                    st,
                    jwtUsernameLog,
                    FileUploadConstants.ERROR_CODE_INVALID_TOTAL_CHUNKS,
                    FileUploadConstants.messageInvalidTotalChunks(),
                    HttpStatus.BAD_REQUEST);
        }

        Path receiveDir = resolveReceiveDir(row);

        long scanMs = verifyAllChunksOnDisk(row, receiveDir, totalChunks, st, uploadId, jwtUsernameLog, dbReceivedBefore);

        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_COMPLETE_UPLOAD,
                uploadId,
                FileUploadConstants.PHASE_COMPLETE,
                FileUploadConstants.STEP_ALL_CHUNKS_VERIFIED,
                "chunk=" + FileUploadLogSupport.chunkProgress(totalChunks, totalChunks) + " prior_status=" + st,
                jwtUsernameLog);

        String safe = FileUploadStorageSupport.safeFileNameComponent(row.getFilename());
        Path temp = receiveDir.resolve(safe + ".part");
        Path finalFile = receiveDir.resolve(safe);

        FileUploadStorageSupport.prepareChunkAssembly(receiveDir, safe);

        long totalStartNanos = FileUploadTimingSupport.startNanos();
        long streamStartNanos = FileUploadTimingSupport.startNanos();
        long assembledBytes;
        try {
            assembledBytes = FileUploadStorageSupport.assembleChunksSequentially(receiveDir, temp, totalChunks);
        } catch (IOException e) {
            FileUploadStorageSupport.cleanupAssemblyTemp(temp);
            log.error(
                    "{} assemble_error upload_id={} jwt_username={} detail={}",
                    FileUploadConstants.LOG_COMPLETE_UPLOAD,
                    uploadId,
                    jwtUsernameLog,
                    e.getMessage(),
                    e);
            throw new BaseException(
                    "Failed to assemble chunks: " + e.getMessage(),
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "UPLOAD_IO_ERROR",
                    false,
                    false,
                    e);
        }

        Long expectedBytes = row.getFilesizebytes();
        if (expectedBytes != null && assembledBytes != expectedBytes) {
            FileUploadStorageSupport.cleanupAssemblyTemp(temp);
            log.info(
                    "{} assemble_size_mismatch upload_id={} error_code={} assembled_bytes={} expected_bytes={} jwt_username={}",
                    FileUploadConstants.LOG_COMPLETE_UPLOAD,
                    uploadId,
                    FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                    assembledBytes,
                    expectedBytes,
                    jwtUsernameLog);
            throwTerminalCompleteFailure(
                    row,
                    uploadId,
                    request,
                    st,
                    jwtUsernameLog,
                    FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                    FileUploadConstants.messageSizeMismatch(assembledBytes, expectedBytes),
                    HttpStatus.BAD_REQUEST);
        }

        try {
            FileUploadStorageSupport.verifyDbFileNameMatchesTarget(row.getFilename(), safe);
        } catch (BaseException e) {
            FileUploadStorageSupport.cleanupAssemblyTemp(temp);
            if (FileUploadConstants.ERROR_CODE_FILE_NAME_MISMATCH.equals(e.getErrorCode())) {
                log.info(
                        "{} file_name_mismatch upload_id={} error_code={} jwt_username={}",
                        FileUploadConstants.LOG_COMPLETE_UPLOAD,
                        uploadId,
                        FileUploadConstants.ERROR_CODE_FILE_NAME_MISMATCH,
                        jwtUsernameLog);
                throwTerminalCompleteFailure(
                        row,
                        uploadId,
                        request,
                        st,
                        jwtUsernameLog,
                        e.getErrorCode(),
                        e.getMessage(),
                        e.getStatus());
            }
            throw e;
        }

        boolean hashVerified = false;
        if (FileUploadHashSupport.contentHashDeclared(row.getContentHash())) {
            try {
                String actualHex = FileUploadStorageSupport.digestSha256Hex(temp);
                if (FileUploadHashSupport.contentHashMismatch(row.getContentHash(), actualHex)) {
                    FileUploadStorageSupport.cleanupAssemblyTemp(temp);
                    log.info(
                            "{} complete_hash_mismatch upload_id={} error_code={} jwt_username={}",
                            FileUploadConstants.LOG_COMPLETE_UPLOAD,
                            uploadId,
                            FileUploadConstants.ERROR_CODE_HASH_MISMATCH,
                            jwtUsernameLog);
                    throwTerminalCompleteFailure(
                            row,
                            uploadId,
                            request,
                            st,
                            jwtUsernameLog,
                            FileUploadConstants.ERROR_CODE_HASH_MISMATCH,
                            FileUploadConstants.MSG_HASH_MISMATCH,
                            HttpStatus.CONFLICT);
                }
                hashVerified = true;
            } catch (BaseException e) {
                throw e;
            } catch (Exception e) {
                FileUploadStorageSupport.cleanupAssemblyTemp(temp);
                throw new BaseException(
                        "Failed to verify file hash: " + e.getMessage(),
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "UPLOAD_IO_ERROR",
                        false,
                        false,
                        e);
            }
        }

        try {
            FileUploadStorageSupport.moveReplacingWithAtomicBestEffort(temp, finalFile);
        } catch (Exception e) {
            FileUploadStorageSupport.cleanupAssemblyTemp(temp);
            log.error(
                    "{} finalize_error upload_id={} temp_path={} dest_path={} jwt_username={}",
                    FileUploadConstants.LOG_COMPLETE_UPLOAD,
                    uploadId,
                    temp,
                    finalFile,
                    jwtUsernameLog,
                    e);
            throw new BaseException(
                    "Failed to finalize file: " + e.getMessage(),
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "UPLOAD_FINALIZE_ERROR",
                    false,
                    false,
                    e);
        }

        schedulePostCommitPhaseBAndRollbackCleanup(receiveDir, safe, uploadId, jwtUsernameLog);

        long streamMs = FileUploadTimingSupport.elapsedMs(streamStartNanos);

        Instant now = Instant.now();
        row.setStatus(FileUploadStatus.statusAfterSinglePutStored(row.getExternaluploadrequired()));
        row.setReceivedat(now);
        row.setCompletedat(null);
        long uploadProgressStartNanos = FileUploadTimingSupport.startNanos();
        fileUploadRepository.save(row);
        long uploadProgressMs = FileUploadTimingSupport.elapsedMs(uploadProgressStartNanos);

        long auditMs;
        long auditStartNanos = FileUploadTimingSupport.startNanos();
        try {
            FileUploadSuccessAuditSupport.logUploadStoredAudit(
                    request, eventTypeIdResolver, auditLogService, row, uploadId, hashVerified);
        } catch (BaseException | DataAccessException e) {
            fileUploadSuccessAuditFailureSupport.handleStoredSuccessAuditFailure(
                    FileUploadConstants.LOG_COMPLETE_UPLOAD,
                    log,
                    uploadId,
                    row,
                    request,
                    e);
        } finally {
            auditMs = FileUploadTimingSupport.elapsedMs(auditStartNanos);
        }

        long totalMs = FileUploadTimingSupport.elapsedMs(totalStartNanos);
        FileUploadLifecycleTiming timing =
                new FileUploadLifecycleTiming()
                        .scanMs(scanMs)
                        .streamMs(streamMs)
                        .uploadProgressMs(uploadProgressMs)
                        .auditMs(auditMs)
                        .totalMs(totalMs);

        FileUploadLogSupport.infoWithTiming(
                log,
                FileUploadConstants.LOG_COMPLETE_UPLOAD,
                uploadId,
                FileUploadConstants.PHASE_COMPLETE,
                FileUploadConstants.STEP_FILE_ASSEMBLED_AND_SAVED_COMPLETE_DONE,
                "status="
                        + row.getStatus()
                        + " hash_verified="
                        + hashVerified
                        + " total_chunks_assembled="
                        + totalChunks
                        + " file_size_bytes="
                        + assembledBytes,
                timing,
                jwtUsernameLog);

        return buildSuccessResponse(uploadId, row, safe, assembledBytes, hashVerified, totalChunks);
    }

    /**
     * Wires disk cleanup to the DB transaction lifecycle.
     * <ul>
     *   <li><b>After commit (Phase B):</b> delete all chunk and temp files — upload is stored, chunks
     *       are no longer needed for retry.</li>
     *   <li><b>After rollback:</b> if we already moved the assembled file to its final path but save/audit
     *       failed, delete that stale final file and assembly temp. All {@code chunk_*} files are kept
     *       so the tablet can call {@code /complete} again with the same chunks.</li>
     * </ul>
     * When no Spring transaction is active (unit tests), Phase B runs inline immediately.
     */
    private void schedulePostCommitPhaseBAndRollbackCleanup(
            Path receiveDir, String safeFileName, String uploadId, String jwtUsernameLog) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            // Phase B: DB is committed — safe to delete chunks; upload is fully stored.
                            runPhaseBChunkCleanup(receiveDir, uploadId, jwtUsernameLog);
                        }

                        @Override
                        public void afterCompletion(int status) {
                            if (status == TransactionSynchronization.STATUS_ROLLED_BACK) {
                                // Phase A failed after move: drop orphan final file, keep chunks for retry.
                                FileUploadStorageSupport.cleanupPhaseACompleteFailure(
                                        receiveDir, safeFileName, uploadId);
                            }
                        }
                    });
        } else {
            runPhaseBChunkCleanup(receiveDir, uploadId, jwtUsernameLog);
        }
    }

    /**
     * Phase B: sweep the receive folder and remove every {@code chunk_*} and {@code *.part}.
     * <p>
     * Called after DB commit, before the HTTP response. If some deletes fail we still return success —
     * the final file is valid; leftover chunks are cleaned up later by the purge job.
     */
    private void runPhaseBChunkCleanup(Path receiveDir, String uploadId, String jwtUsernameLog) {
        int deleteFailures = FileUploadStorageSupport.finalizeChunkedSuccess(receiveDir, uploadId);
        if (deleteFailures > 0) {
            FileUploadLogSupport.warn(
                    log,
                    FileUploadConstants.LOG_COMPLETE_UPLOAD,
                    uploadId,
                    FileUploadConstants.PHASE_COMPLETE,
                    "phase_b_cleanup_incomplete",
                    "delete_failures=" + deleteFailures,
                    jwtUsernameLog);
        } else {
            FileUploadLogSupport.info(
                    log,
                    FileUploadConstants.LOG_COMPLETE_UPLOAD,
                    uploadId,
                    FileUploadConstants.PHASE_COMPLETE,
                    FileUploadConstants.STEP_TEMP_CHUNKS_DELETED,
                    "delete_failures=0",
                    jwtUsernameLog);
        }
    }

    /**
     * Scans disk for {@code chunk_N} files. When gaps exist, reconciles {@code receivedchunks} to the on-disk count,
     * sets status to {@code receiving}, persists, and throws {@link FileUploadChunksMissingException}.
     * HTTP 409 when {@code priorStatus} is {@code receiving}; HTTP 400 when {@code priorStatus} is {@code received}.
     *
     * @return disk scan duration in milliseconds when all chunks are present
     */
    private long verifyAllChunksOnDisk(
            FileUpload row,
            Path receiveDir,
            int totalChunks,
            String priorStatus,
            String uploadId,
            String jwtUsernameLog,
            int dbReceivedBefore) {
        List<Integer> missing;
        long scanStartNanos = FileUploadTimingSupport.startNanos();
        try {
            missing = FileUploadStorageSupport.findMissingChunkNumbers(receiveDir, totalChunks);
        } catch (IOException e) {
            log.error(
                    "{} chunk_verify_error upload_id={} prior_status={} total_chunks={} detail={} jwt_username={}",
                    FileUploadConstants.LOG_COMPLETE_UPLOAD,
                    uploadId,
                    priorStatus,
                    totalChunks,
                    e.getMessage(),
                    jwtUsernameLog,
                    e);
            throw new BaseException(
                    "Failed to verify chunks on disk: " + e.getMessage(),
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "UPLOAD_CHUNK_VERIFY_ERROR",
                    false,
                    false,
                    e);
        }
        long scanMs = FileUploadTimingSupport.elapsedMs(scanStartNanos);
        if (!missing.isEmpty()) {
            int onDisk = totalChunks - missing.size();
            row.setReceivedchunks(onDisk);
            row.setStatus(FileUploadStatus.RECEIVING.asDb());
            long uploadProgressStartNanos = FileUploadTimingSupport.startNanos();
            fileUploadRepository.save(row);
            long uploadProgressMs = FileUploadTimingSupport.elapsedMs(uploadProgressStartNanos);
            HttpStatus httpStatus =
                    FileUploadStatus.RECEIVING.asDb().equals(priorStatus)
                            ? HttpStatus.CONFLICT
                            : HttpStatus.BAD_REQUEST;
            boolean earlyComplete = FileUploadStatus.RECEIVING.asDb().equals(priorStatus);
            FileUploadLifecycleTiming timing =
                    new FileUploadLifecycleTiming().scanMs(scanMs).uploadProgressMs(uploadProgressMs);
            FileUploadLogSupport.warnWithTiming(
                    log,
                    FileUploadConstants.LOG_COMPLETE_UPLOAD,
                    uploadId,
                    FileUploadConstants.PHASE_COMPLETE,
                    FileUploadConstants.STEP_COMPLETE_BLOCKED_MISSING_CHUNKS,
                    "prior_status="
                            + priorStatus
                            + " error_code="
                            + FileUploadConstants.ERROR_CODE_CHUNKS_MISSING
                            + " http_status="
                            + httpStatus.value()
                            + " missing_count="
                            + missing.size()
                            + " chunk="
                            + FileUploadLogSupport.chunkProgress(onDisk, totalChunks)
                            + " db_received_before="
                            + dbReceivedBefore
                            + " missing_sample="
                            + summarizeMissingChunksForLog(missing),
                    timing,
                    jwtUsernameLog);
            if (earlyComplete) {
                FileUploadLogSupport.info(
                        log,
                        FileUploadConstants.LOG_COMPLETE_UPLOAD,
                        uploadId,
                        FileUploadConstants.PHASE_COMPLETE,
                        "chunks_missing_early_complete",
                        "action=put_missing_chunks_then_retry_complete",
                        jwtUsernameLog);
            } else {
                FileUploadLogSupport.info(
                        log,
                        FileUploadConstants.LOG_COMPLETE_UPLOAD,
                        uploadId,
                        FileUploadConstants.PHASE_COMPLETE,
                        "chunks_missing_repair_mode",
                        "action=downgraded_to_receiving",
                        jwtUsernameLog);
            }
            throw new FileUploadChunksMissingException(
                    uploadId,
                    FileUploadConstants.messageChunksMissingRepairMode(missing.size()),
                    missing,
                    onDisk,
                    totalChunks,
                    httpStatus);
        }
        return scanMs;
    }

    /** Caps missing-chunk lists in logs so large uploads stay readable in CloudWatch. */
    private static String summarizeMissingChunksForLog(List<Integer> missing) {
        if (missing.isEmpty()) {
            return "[]";
        }
        int cap = 20;
        if (missing.size() <= cap) {
            return missing.toString();
        }
        return missing.subList(0, cap) + "...+" + (missing.size() - cap) + " more";
    }

    private FileUploadCompleteResponse buildIdempotentResponse(String uploadId, FileUpload row) {
        String safe = FileUploadStorageSupport.safeFileNameComponent(row.getFilename());
        long fileSize = row.getFilesizebytes() == null ? 0L : row.getFilesizebytes();
        try {
            Path receiveDir = resolveReceiveDir(row);
            Path finalFile = receiveDir.resolve(safe);
            if (Files.isRegularFile(finalFile)) {
                fileSize = Files.size(finalFile);
            }
        } catch (Exception e) {
            log.warn(
                    "{} idempotent_file_size_fallback upload_id={} detail={}",
                    FileUploadConstants.LOG_COMPLETE_UPLOAD,
                    uploadId,
                    e.getMessage());
        }
        boolean hashVerified = FileUploadHashSupport.contentHashDeclared(row.getContentHash());
        int totalChunks = row.getTotalchunks() == null ? 0 : row.getTotalchunks();
        return buildSuccessResponse(uploadId, row, safe, fileSize, hashVerified, totalChunks);
    }

    private FileUploadCompleteResponse buildSuccessResponse(
            String uploadId,
            FileUpload row,
            String safeFileName,
            long fileSizeBytes,
            boolean hashVerified,
            int totalChunksAssembled) {
        return FileUploadCompleteResponse.builder()
                .uploadId(uploadId)
                .status(row.getStatus())
                .fileName(safeFileName)
                .fileSizeBytes(fileSizeBytes)
                .hashVerified(hashVerified)
                .totalChunksAssembled(totalChunksAssembled)
                .message(FileUploadSuccessAuditSupport.storedSuccessMessage(row))
                .build();
    }

    private Path resolveReceiveDir(FileUpload row) {
        Path base = Path.of(edgeProperties.getApp().getUploadsPath()).toAbsolutePath().normalize();
        return FileUploadStorageSupport.resolveReceiveDirectory(
                base, row.getUploadedbydevice(), row.getLocalpath());
    }

    private void throwTerminalCompleteFailure(
            FileUpload row,
            String uploadId,
            HttpServletRequest request,
            String priorStatus,
            String jwtUsernameLog,
            String errorCode,
            String errorDetail,
            HttpStatus httpStatus) {
        log.info(
                "{} terminal_failure upload_id={} error_code={} phase=complete prior_status={} retry=false jwt_username={}",
                FileUploadConstants.LOG_COMPLETE_UPLOAD,
                uploadId,
                errorCode,
                priorStatus,
                jwtUsernameLog);
        publishTerminalBusinessFailure(row, uploadId, request, errorCode, errorDetail);
        throw new BaseException(
                errorDetail,
                httpStatus,
                errorCode,
                true,
                false,
                FileUploadStatus.FAILED.asDb());
    }

    private void publishTerminalBusinessFailure(
            FileUpload row,
            String uploadId,
            HttpServletRequest request,
            String errorCode,
            String detail) {
        String ip = ClientIpResolver.resolve(request);
        eventPublisher.publishEvent(
                new FileUploadTerminalBusinessFailedEvent(
                        uploadId,
                        errorCode == null ? "" : errorCode,
                        detail == null ? "" : detail,
                        resolveAuditActorFromJwt(),
                        StringUtils.hasText(ip) ? ip : null,
                        row.getFilename(),
                        row.getFilesizebytes(),
                        FileUploadFailurePhase.COMPLETE));
    }

    private static String resolveAuditActorFromJwt() {
        Optional<String> jwtUsername = JwtUsernameExtractor.resolveUsernameFromSecurityContext();
        String uploadedBy = jwtUsername.orElse(null);
        return StringUtils.hasText(uploadedBy) ? uploadedBy : null;
    }
}
