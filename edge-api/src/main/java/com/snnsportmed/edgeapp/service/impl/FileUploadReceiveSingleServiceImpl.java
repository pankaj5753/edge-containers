package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.dto.response.FileUploadSinglePutResponse;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadFailurePhase;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.enums.FileUploadStrategy;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.security.JwtUsernameExtractor;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.service.FileUploadReceiveSingleService;
import com.snnsportmed.edgeapp.upload.FileUploadReceiveFailedEvent;
import com.snnsportmed.edgeapp.upload.FileUploadTerminalBusinessFailedEvent;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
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
 * Receives a single-PUT file body and marks the row {@code transfer_pending} or {@code local_only} when stored.
 * <p>
 * Terminal business errors ({@code SIZE_MISMATCH}, {@code HASH_MISMATCH}, {@code FILE_NAME_MISMATCH}) publish
 * {@link FileUploadTerminalBusinessFailedEvent} and throw with {@code retry=false}; {@code status=failed} is
 * persisted after rollback via {@link com.snnsportmed.edgeapp.upload.FileUploadTerminalBusinessFailureListener}.
 * <p>
 * Disk flow: stream body to {@code filename.part}, verify size/hash, then move to the final filename
 * (move removes the {@code .part} on success). If anything fails after writing starts, a {@code finally}
 * block calls {@link FileUploadStorageSupport#cleanupFailedSingleReceive} so temps or orphan final
 * files are not left behind.
 */
@Service
@RequiredArgsConstructor
public class FileUploadReceiveSingleServiceImpl implements FileUploadReceiveSingleService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadReceiveSingleServiceImpl.class);
    private static final int ERROR_DETAIL_MAX_LEN = 512;

    private final EdgeProperties edgeProperties;
    private final FileUploadRepository fileUploadRepository;
    private final AuditLogService auditLogService;
    private final EventTypeIdResolver eventTypeIdResolver;
    private final ApplicationEventPublisher eventPublisher;
    private final FileUploadSuccessAuditFailureSupport fileUploadSuccessAuditFailureSupport;

    private final ConcurrentHashMap<String, Object> activeSingleReceives = new ConcurrentHashMap<>();

    /**
     * Entry point for single-PUT receive; serializes concurrent requests per {@code upload_id}.
     * 1. Validates {@code upload_id} and Bearer token.
     * 2. Rejects with 409 when another receive is already in flight for this upload.
     * 3. Delegates to the transactional receive logic and always releases the in-memory lock.
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @NonNull
    public FileUploadSinglePutResponse receiveSingleUpload(String uploadId, HttpServletRequest request) {
        FileUploadValidationSupport.validateUploadIdParam(uploadId);
        FileUploadValidationSupport.validateBearerPresent(request);

        Object inFlightLock = new Object();
        Object existing = activeSingleReceives.putIfAbsent(uploadId, inFlightLock);
        if (existing != null) {
            throw new BaseException(
                    "Another receive is in progress for this upload_id",
                    HttpStatus.CONFLICT,
                    FileUploadConstants.ERROR_CODE_UPLOAD_RECEIVE_IN_PROGRESS,
                    true,
                    false);
        }
        try {
            return receiveSingleUploadInTransaction(uploadId, request);
        } finally {
            activeSingleReceives.remove(uploadId, inFlightLock);
        }
    }

    /**
     * Stores the full file body inside one DB transaction.
     * 1. Locks the upload row and checks strategy and eligible status ({@code initiated} only).
     * 2. Verifies Content-Length matches declared file size when the header is present.
     * 3. Streams body to a temp file while computing SHA-256, then moves to the final path.
     * 4. Compares digest to {@code content_hash} from initiate; sets {@code transfer_pending} or {@code local_only} on success.
     * 5. Writes {@code FILE_UPLOAD_LOCAL_ONLY} or transfer-pending audit on success; returns status and local path.
     * <p>
     * Returns 409 when status is {@code completed}, {@code transfer_inprogress}, {@code transfer_pending},
     * {@code failed}, or {@code local_only} (no failure audit for status rejection).
     * Note: non-terminal validation errors publish {@link FileUploadReceiveFailedEvent} for audit after rollback.
     * Terminal size/hash/name mismatches set {@code status=failed} after rollback (see class JavaDoc).
     */
    private FileUploadSinglePutResponse receiveSingleUploadInTransaction(
            String uploadId, HttpServletRequest request) {
        FileUpload row = fileUploadRepository
                .findByUploadidForUpdate(uploadId)
                .orElseThrow(
                        () -> new BaseException(
                                "Unknown upload_id",
                                HttpStatus.NOT_FOUND,
                                FileUploadConstants.ERROR_CODE_UPLOAD_NOT_FOUND,
                                true,
                                false));

        if (!FileUploadStrategy.SINGLE.name().equalsIgnoreCase(row.getUploadstrategy())) {
            throw auditAndFail(
                    row,
                    uploadId,
                    request,
                    new BaseException(
                            "This upload is not single-strategy; use chunked API",
                            HttpStatus.BAD_REQUEST,
                            FileUploadConstants.ERROR_CODE_STRATEGY_NOT_SINGLE,
                            true,
                            false));
        }

        String st = row.getStatus();
        String jwtUsernameLog =
                FileUploadConstants.jwtUsernameForLog(
                        JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse(null));
        if (!FileUploadStatus.isSinglePutReceiveEligible(st)) {
            throw FileUploadValidationSupport.rejectReceiveStatusNotEligible(
                    log,
                    FileUploadConstants.LOG_RECEIVE_UPLOAD,
                    uploadId,
                    "a single-PUT",
                    st,
                    jwtUsernameLog);
        }

        String clientIpStart = ClientIpResolver.resolve(request);
        long contentLengthHdr = request.getContentLengthLong();
        String contentLengthStr = contentLengthHdr < 0 ? "unknown" : String.valueOf(contentLengthHdr);
        String contentTypeHdr =
                StringUtils.hasText(request.getContentType()) ? request.getContentType() : "-";
        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_RECEIVE_UPLOAD,
                uploadId,
                FileUploadConstants.PHASE_RECEIVE_SINGLE,
                "receive_ready",
                "file_name="
                        + row.getFilename()
                        + " file_type="
                        + row.getFiletype()
                        + " row_status="
                        + st
                        + " expected_bytes="
                        + row.getFilesizebytes()
                        + " upload_strategy="
                        + row.getUploadstrategy()
                        + " external_upload_required="
                        + row.getExternaluploadrequired()
                        + " client_ip="
                        + (StringUtils.hasText(clientIpStart) ? clientIpStart : "-")
                        + " content_type="
                        + contentTypeHdr
                        + " content_length="
                        + contentLengthStr,
                jwtUsernameLog);

        Long expectedFileBytes = row.getFilesizebytes();
        if (expectedFileBytes != null && contentLengthHdr >= 0 && contentLengthHdr != expectedFileBytes) {
            throwTerminalSingleFailure(
                    row,
                    uploadId,
                    request,
                    st,
                    jwtUsernameLog,
                    FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                    FileUploadConstants.messageSizeMismatch(contentLengthHdr, expectedFileBytes),
                    HttpStatus.BAD_REQUEST);
        }

        Path base = Path.of(edgeProperties.getApp().getUploadsPath()).toAbsolutePath().normalize();
        Path receiveDir;
        try {
            receiveDir = FileUploadStorageSupport.resolveReceiveDirectory(
                    base, row.getUploadedbydevice(), row.getLocalpath());
        } catch (BaseException e) {
            throw auditAndFail(row, uploadId, request, e);
        }

        try {
            FileUploadStorageSupport.ensureDirectoryHierarchy(receiveDir);
        } catch (IOException e) {
            throw auditAndFail(
                    row,
                    uploadId,
                    request,
                    new BaseException(
                            "Failed to create upload directory: " + e.getMessage(),
                            HttpStatus.INTERNAL_SERVER_ERROR,
                            "UPLOAD_IO_ERROR",
                            false,
                            false,
                            e));
        }

        String safe = FileUploadStorageSupport.safeFileNameComponent(row.getFilename());
        Path temp = receiveDir.resolve(safe + ".part");
        Path finalFile = receiveDir.resolve(safe);

        try {
            FileUploadStorageSupport.verifyDbFileNameMatchesTarget(row.getFilename(), safe);
        } catch (BaseException e) {
            if (isTerminalSingleBusinessCode(e.getErrorCode())) {
                throwTerminalSingleFailure(
                        row, uploadId, request, st, jwtUsernameLog, e.getErrorCode(), e.getMessage(), e.getStatus());
            }
            throw auditAndFail(row, uploadId, request, e);
        }

        final MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw auditAndFail(
                    row,
                    uploadId,
                    request,
                    new BaseException(
                            "SHA-256 not available",
                            HttpStatus.INTERNAL_SERVER_ERROR,
                            "HASH_ALGORITHM_ERROR",
                            false,
                            false,
                            e));
        }

        // Track disk state so finally can remove partial files if verify, move, or DB save fails.
        boolean movedToFinal = false;
        boolean storedSuccessfully = false;
        long written;
        boolean hashVerified = false;
        long totalStartNanos = FileUploadTimingSupport.startNanos();
        long streamMs;
        long uploadProgressMs;
        try {
            long streamStartNanos = FileUploadTimingSupport.startNanos();
            try (InputStream in = request.getInputStream();
                    OutputStream out = FileUploadStorageSupport.newOutputStreamTruncating(temp)) {
                written = FileUploadStorageSupport.copyStreamCountingAndDigesting(in, out, md);
            }

            if (row.getFilesizebytes() == null || !row.getFilesizebytes().equals(written)) {
                log.info(
                        "{} receive_size_mismatch upload_id={} written_bytes={} expected_bytes={} temp_path={} jwt_username={}",
                        FileUploadConstants.LOG_RECEIVE_UPLOAD,
                        uploadId,
                        written,
                        row.getFilesizebytes() == null ? -1L : row.getFilesizebytes(),
                        temp,
                        jwtUsernameLog);
                throwTerminalSingleFailure(
                        row,
                        uploadId,
                        request,
                        st,
                        jwtUsernameLog,
                        FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                        FileUploadConstants.messageSizeMismatch(
                                written, row.getFilesizebytes() == null ? -1L : row.getFilesizebytes()),
                        HttpStatus.BAD_REQUEST);
            }

            String actualHex = HexFormat.of().formatHex(md.digest());
            if (FileUploadHashSupport.contentHashDeclared(row.getContentHash())) {
                if (FileUploadHashSupport.contentHashMismatch(row.getContentHash(), actualHex)) {
                    log.info(
                            "{} receive_hash_mismatch upload_id={} actual_sha256_prefix={} expected_sha256_prefix={} jwt_username={}",
                            FileUploadConstants.LOG_RECEIVE_UPLOAD,
                            uploadId,
                            actualHex.length() >= 16 ? actualHex.substring(0, 16) : actualHex,
                            FileUploadHashSupport.extractExpectedHex(row.getContentHash()).length() >= 16
                                    ? FileUploadHashSupport.extractExpectedHex(row.getContentHash())
                                            .substring(0, 16)
                                    : FileUploadHashSupport.extractExpectedHex(row.getContentHash()),
                            jwtUsernameLog);
                    throwTerminalSingleFailure(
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
                log.info(
                        "{} receive_sha_verified upload_id={} safe_file_name={} hash_verified=true sha256_prefix={} jwt_username={}",
                        FileUploadConstants.LOG_RECEIVE_UPLOAD,
                        uploadId,
                        safe,
                        actualHex.length() >= 16 ? actualHex.substring(0, 16) : actualHex,
                        jwtUsernameLog);
            }

            try {
                FileUploadStorageSupport.moveReplacingWithAtomicBestEffort(temp, finalFile);
            } catch (Exception e) {
                log.error(
                        "{} finalize_error upload_id={} temp_path={} dest_path={} jwt_username={}",
                        FileUploadConstants.LOG_RECEIVE_UPLOAD,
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
            // Move succeeded: .part is gone; if DB save fails below, finally/rollback must remove final file.
            movedToFinal = true;
            streamMs = FileUploadTimingSupport.elapsedMs(streamStartNanos);

            Instant now = Instant.now();
            row.setStatus(FileUploadStatus.statusAfterSinglePutStored(row.getExternaluploadrequired()));
            row.setReceivedat(now);
            row.setCompletedat(null);
            long uploadProgressStartNanos = FileUploadTimingSupport.startNanos();
            fileUploadRepository.save(row);
            uploadProgressMs = FileUploadTimingSupport.elapsedMs(uploadProgressStartNanos);
            storedSuccessfully = true;
            scheduleSinglePutRollbackCleanup(receiveDir, safe, uploadId);
        } catch (BaseException e) {
            if (isTerminalSingleBusinessCode(e.getErrorCode())) {
                throw e;
            }
            throw auditAndFail(row, uploadId, request, e);
        } catch (Exception e) {
            log.error(
                    "{} stream_io_error upload_id={} temp_path={} jwt_username={}",
                    FileUploadConstants.LOG_RECEIVE_UPLOAD,
                    uploadId,
                    temp,
                    jwtUsernameLog,
                    e);
            throw auditAndFail(
                    row,
                    uploadId,
                    request,
                    new BaseException(
                            "Failed to store upload: " + e.getMessage(),
                            HttpStatus.INTERNAL_SERVER_ERROR,
                            "UPLOAD_IO_ERROR",
                            false,
                            false,
                            e));
        } finally {
            // On store failure: delete .part and, if move already ran, the orphan final file.
            if (!storedSuccessfully) {
                FileUploadStorageSupport.cleanupFailedSingleReceive(receiveDir, safe, movedToFinal, uploadId);
            }
        }

        long auditMs;
        int auditEventTypeId = 0;
        long auditStartNanos = FileUploadTimingSupport.startNanos();
        try {
            auditEventTypeId =
                    FileUploadSuccessAuditSupport.logUploadStoredAudit(
                            request, eventTypeIdResolver, auditLogService, row, uploadId, hashVerified);
        } catch (BaseException | DataAccessException e) {
            fileUploadSuccessAuditFailureSupport.handleStoredSuccessAuditFailure(
                    FileUploadConstants.LOG_RECEIVE_UPLOAD,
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
                        .streamMs(streamMs)
                        .uploadProgressMs(uploadProgressMs)
                        .auditMs(auditMs)
                        .totalMs(totalMs);

        String clientIpDone = ClientIpResolver.resolve(request);
        FileUploadLogSupport.infoWithTiming(
                log,
                FileUploadConstants.LOG_RECEIVE_UPLOAD,
                uploadId,
                FileUploadConstants.PHASE_RECEIVE_SINGLE,
                FileUploadConstants.STEP_RECEIVE_FINISHED,
                "safe_file_name="
                        + safe
                        + " bytes_written="
                        + written
                        + " hash_verified="
                        + hashVerified
                        + " final_path="
                        + finalFile.toAbsolutePath()
                        + " status="
                        + row.getStatus()
                        + " external_upload_required="
                        + row.getExternaluploadrequired()
                        + " audit_event_type_id="
                        + auditEventTypeId
                        + " client_ip="
                        + (StringUtils.hasText(clientIpDone) ? clientIpDone : "-"),
                timing,
                jwtUsernameLog);

        return FileUploadSinglePutResponse.builder()
                .uploadId(uploadId)
                .status(row.getStatus())
                .fileName(safe)
                .fileSizeBytes(written)
                .hashVerified(hashVerified)
                .message(FileUploadSuccessAuditSupport.storedSuccessMessage(row))
                .build();
    }

    /**
     * If the DB transaction rolls back after the final file was moved and saved, remove the orphan final file.
     */
    private void scheduleSinglePutRollbackCleanup(Path receiveDir, String safeFileName, String uploadId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCompletion(int status) {
                            if (status == TransactionSynchronization.STATUS_ROLLED_BACK) {
                                FileUploadStorageSupport.cleanupFailedSingleReceive(
                                        receiveDir, safeFileName, true, uploadId);
                            }
                        }
                    });
        }
    }

    private void throwTerminalSingleFailure(
            FileUpload row,
            String uploadId,
            HttpServletRequest request,
            String priorStatus,
            String jwtUsernameLog,
            String errorCode,
            String errorDetail,
            HttpStatus httpStatus) {
        log.info(
                "{} terminal_failure upload_id={} error_code={} phase=single_receive prior_status={} retry=false jwt_username={}",
                FileUploadConstants.LOG_RECEIVE_UPLOAD,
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
                        FileUploadFailurePhase.SINGLE_RECEIVE));
    }

    private static boolean isTerminalSingleBusinessCode(String errorCode) {
        return FileUploadConstants.ERROR_CODE_SIZE_MISMATCH.equals(errorCode)
                || FileUploadConstants.ERROR_CODE_HASH_MISMATCH.equals(errorCode)
                || FileUploadConstants.ERROR_CODE_FILE_NAME_MISMATCH.equals(errorCode);
    }

    private BaseException auditAndFail(FileUpload row, String uploadId, HttpServletRequest request, BaseException ex) {
        publishReceiveFailure(row, uploadId, request, ex.getErrorCode(), ex.getMessage());
        return ex;
    }

    private void publishReceiveFailure(
            FileUpload row, String uploadId, HttpServletRequest request, String errorCode, String detail) {
        String ip = ClientIpResolver.resolve(request);
        eventPublisher.publishEvent(
                new FileUploadReceiveFailedEvent(
                        uploadId,
                        errorCode == null ? "" : errorCode,
                        truncateDetail(detail),
                        resolveAuditActorFromJwt(),
                        StringUtils.hasText(ip) ? ip : null,
                        row.getFilename(),
                        row.getFilesizebytes(),
                        FileUploadFailurePhase.SINGLE_RECEIVE));
    }

    private static String resolveAuditActorFromJwt() {
        Optional<String> jwtUsername = JwtUsernameExtractor.resolveUsernameFromSecurityContext();
        String uploadedBy = jwtUsername.orElse(null);
        return StringUtils.hasText(uploadedBy) ? uploadedBy : null;
    }

    private static String truncateDetail(String d) {
        if (!StringUtils.hasText(d)) {
            return "";
        }
        return d.length() <= ERROR_DETAIL_MAX_LEN ? d : d.substring(0, ERROR_DETAIL_MAX_LEN);
    }

    public static String safeFileNameComponent(String name) {
        return FileUploadStorageSupport.safeFileNameComponent(name);
    }
}
