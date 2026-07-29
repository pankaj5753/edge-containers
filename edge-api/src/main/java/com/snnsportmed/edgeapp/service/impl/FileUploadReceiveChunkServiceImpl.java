package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.dto.response.FileUploadChunkReceivedResponse;
import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadFailurePhase;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.enums.FileUploadStrategy;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.security.JwtUsernameExtractor;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.service.FileUploadChunkMetadataService;
import com.snnsportmed.edgeapp.service.FileUploadReceiveChunkService;
import com.snnsportmed.edgeapp.service.UploadInFlightRegistry;
import com.snnsportmed.edgeapp.upload.FileUploadReceiveFailedEvent;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class FileUploadReceiveChunkServiceImpl implements FileUploadReceiveChunkService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadReceiveChunkServiceImpl.class);
    private static final int ERROR_DETAIL_MAX_LEN = 512;

    private final EdgeProperties edgeProperties;
    private final FileUploadRepository fileUploadRepository;
    private final AuditLogService auditLogService;
    private final EventTypeIdResolver eventTypeIdResolver;
    private final FileUploadReceiveFailurePersistence fileUploadReceiveFailurePersistence;
    private final FileUploadSuccessAuditFailureSupport fileUploadSuccessAuditFailureSupport;
    private final FileUploadChunkMetadataService fileUploadChunkMetadataService;
    private final UploadInFlightRegistry uploadInFlightRegistry;

    private final ConcurrentHashMap<String, Object> chunkIoLocks = new ConcurrentHashMap<>();

    /**
     * Stores one chunk of a chunked upload on the Edge device.
     * 1. Validates {@code upload_id}, Bearer token, strategy, and chunk number range.
     * 2. Computes expected chunk size; bad geometry or Content-Length mismatch marks the upload failed.
     * 3. Returns 409 when {@code POST /complete} is in flight ({@code UPLOAD_RECEIVE_IN_PROGRESS}, {@code retry=true}),
     *    or when status is terminal ({@code completed}, {@code transfer_inprogress}, {@code transfer_pending},
     *    {@code failed}, or {@code local_only}).
     * 4. Allows chunk PUT at {@code received} for idempotent repair; status after store follows disk truth.
     * 5. Streams the body to {@code chunk_N.part}, then atomically moves it to {@code chunk_N}.
     * 6. Updates received-chunk count via {@link FileUploadChunkMetadataService} and writes audit logs.
     * 7. Returns status {@code receiving} or {@code received} with chunk progress.
     * <p>
     * Terminal validation errors write a {@code FILE_UPLOAD_FAILED} audit ({@code phase=chunk_receive}) but do not
     * change row status; tablet may retry the chunk PUT. Terminal {@code status=failed} is set only on
     * {@code POST /complete} business failures. Success audit failures return HTTP 200 with a compensating
     * {@code FILE_UPLOAD_CHUNK_AUDIT_FAILED} audit.
     * <p>
     * Production log key: {@code receive_chunk:chunk_written}. Blocked while complete is in flight
     * ({@code UPLOAD_RECEIVE_IN_PROGRESS}).
     */
    @Override
    @NonNull
    public FileUploadChunkReceivedResponse receiveChunk(String uploadId, int chunkNumber, HttpServletRequest request) {
        FileUploadValidationSupport.validateUploadIdParam(uploadId);
        FileUploadValidationSupport.validateBearerPresent(request);

        FileUpload row =
                fileUploadRepository
                        .findByUploadid(uploadId)
                        .orElseThrow(
                                () ->
                                        new BaseException(
                                                "Unknown upload_id",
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

        String status = row.getStatus();
        String jwtUsernameLog =
                FileUploadConstants.jwtUsernameForLog(
                        JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse(null));
        FileUploadLogSupport.debug(
                log,
                FileUploadConstants.LOG_RECEIVE_CHUNK,
                uploadId,
                FileUploadConstants.PHASE_RECEIVE_CHUNK,
                "receive_started",
                "chunk_number=" + chunkNumber + " status=" + status,
                jwtUsernameLog);
        if (uploadInFlightRegistry.isCompleteInProgress(uploadId)) {
            throw FileUploadValidationSupport.rejectChunkReceiveWhenCompleteInProgress(
                    log, FileUploadConstants.LOG_RECEIVE_CHUNK, uploadId, jwtUsernameLog);
        }
        if (!FileUploadStatus.isChunkReceiveEligible(status)) {
            throw FileUploadValidationSupport.rejectReceiveStatusNotEligible(
                    log,
                    FileUploadConstants.LOG_RECEIVE_CHUNK,
                    uploadId,
                    "chunk receive",
                    status,
                    jwtUsernameLog);
        }

        Integer tc = row.getTotalchunks();
        if (tc == null || chunkNumber < 1 || chunkNumber > tc) {
            persistTerminalFailure(
                    row,
                    uploadId,
                    request,
                    FileUploadConstants.ERROR_CODE_INVALID_CHUNK_NUMBER,
                    FileUploadConstants.messageInvalidChunkNumber(chunkNumber, tc));
            throw new BaseException(
                    FileUploadConstants.messageInvalidChunkNumber(chunkNumber, tc),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_INVALID_CHUNK_NUMBER,
                    true,
                    false);
        }

        long chunkSizeBytes = edgeProperties.getFileUploadProperties().getDefaultChunkSizeBytes();
        Long fileSizeBytes = row.getFilesizebytes();
        if (fileSizeBytes == null) {
            throw new BaseException(
                    "Upload has no file_size_bytes",
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                    true,
                    false);
        }
        long expected =
                computeExpectedChunkSize(chunkNumber, row.getTotalchunks(), fileSizeBytes, chunkSizeBytes);
        if (expected < 0) {
            String detail = "Invalid upload chunk geometry (file_size_bytes vs total_chunks)";
            persistTerminalFailure(row, uploadId, request, FileUploadConstants.ERROR_CODE_SIZE_MISMATCH, detail);
            throw new BaseException(
                    detail,
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                    true,
                    true);
        }

        long contentLenHdr = request.getContentLengthLong();
        if (contentLenHdr >= 0 && contentLenHdr != expected) {
            persistTerminalFailure(
                    row,
                    uploadId,
                    request,
                    FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                    FileUploadConstants.messageChunkSizeMismatch(chunkNumber, contentLenHdr, expected));
            throw new BaseException(
                    FileUploadConstants.messageChunkSizeMismatch(chunkNumber, contentLenHdr, expected),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                    true,
                    true);
        }

        Path uploadsBase = Path.of(edgeProperties.getApp().getUploadsPath()).toAbsolutePath().normalize();
        Path dir;
        try {
            dir = FileUploadStorageSupport.resolveReceiveDirectory(
                    uploadsBase, row.getUploadedbydevice(), row.getLocalpath());
        } catch (BaseException e) {
            persistTerminalFailure(row, uploadId, request, e.getErrorCode(), e.getMessage());
            throw e;
        }

        try {
            FileUploadStorageSupport.ensureDirectoryHierarchy(dir);
        } catch (IOException e) {
            persistTerminalFailure(
                    row,
                    uploadId,
                    request,
                    "UPLOAD_IO_ERROR",
                    "Failed to create upload directory: " + e.getMessage());
            throw new BaseException(
                    "Failed to create upload directory: " + e.getMessage(),
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "UPLOAD_IO_ERROR",
                    false,
                    false,
                    e);
        }

        Path chunkFile = dir.resolve("chunk_" + chunkNumber);
        boolean existedBefore = Files.exists(chunkFile);
        Path temp = dir.resolve("chunk_" + chunkNumber + ".part");

        String chunkLockKey = uploadId + ":" + chunkNumber;
        Object chunkLock = chunkIoLocks.computeIfAbsent(chunkLockKey, k -> new Object());
        long totalStartNanos = FileUploadTimingSupport.startNanos();
        long written;
        long streamMs;
        synchronized (chunkLock) {
            long streamStartNanos = FileUploadTimingSupport.startNanos();
            try (InputStream in = request.getInputStream();
                    OutputStream out = FileUploadStorageSupport.newOutputStreamTruncating(temp)) {
                written = FileUploadStorageSupport.copyStreamCounting(in, out, expected);
            } catch (IOException e) {
                FileUploadStorageSupport.deleteIfExists(temp);
                if (FileUploadStorageSupport.IO_MSG_CHUNK_TOO_LARGE.equals(e.getMessage())) {
                    persistTerminalFailure(
                            row,
                            uploadId,
                            request,
                            FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                            FileUploadConstants.messageChunkSizeMismatch(chunkNumber, expected + 1, expected));
                    throw new BaseException(
                            FileUploadConstants.messageChunkSizeMismatch(chunkNumber, expected + 1, expected),
                            HttpStatus.BAD_REQUEST,
                            FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                            true,
                            true);
                }
                log.error(
                        "{} upload_id={} phase={} step={} chunk_number={} rewrite={} temp_path={} | user={}",
                        FileUploadConstants.LOG_RECEIVE_CHUNK,
                        uploadId,
                        FileUploadConstants.PHASE_RECEIVE_CHUNK,
                        FileUploadConstants.STEP_DISK_WRITE_FAILED,
                        chunkNumber,
                        existedBefore,
                        temp,
                        jwtUsernameLog,
                        e);
                persistTerminalFailure(
                        row,
                        uploadId,
                        request,
                        "UPLOAD_IO_ERROR",
                        "Failed to store chunk: " + e.getMessage());
                throw new BaseException(
                        "Failed to store chunk: " + e.getMessage(),
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "UPLOAD_IO_ERROR",
                        false,
                        false,
                        e);
            } catch (Exception e) {
                FileUploadStorageSupport.deleteIfExists(temp);
                log.error(
                        "{} upload_id={} phase={} step={} chunk_number={} rewrite={} temp_path={} | user={}",
                        FileUploadConstants.LOG_RECEIVE_CHUNK,
                        uploadId,
                        FileUploadConstants.PHASE_RECEIVE_CHUNK,
                        FileUploadConstants.STEP_DISK_WRITE_FAILED,
                        chunkNumber,
                        existedBefore,
                        temp,
                        jwtUsernameLog,
                        e);
                persistTerminalFailure(
                        row,
                        uploadId,
                        request,
                        "UPLOAD_IO_ERROR",
                        "Failed to store chunk: " + e.getMessage());
                throw new BaseException(
                        "Failed to store chunk: " + e.getMessage(),
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "UPLOAD_IO_ERROR",
                        false,
                        false,
                        e);
            }

            if (written != expected) {
                FileUploadStorageSupport.deleteIfExists(temp);
                persistTerminalFailure(
                        row,
                        uploadId,
                        request,
                        FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                        FileUploadConstants.messageChunkSizeMismatch(chunkNumber, written, expected));
                throw new BaseException(
                        FileUploadConstants.messageChunkSizeMismatch(chunkNumber, written, expected),
                        HttpStatus.BAD_REQUEST,
                        FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                        true,
                        true);
            }

            try {
                FileUploadStorageSupport.moveReplacingWithAtomicBestEffort(temp, chunkFile);
            } catch (Exception e) {
                FileUploadStorageSupport.deleteIfExists(temp);
                log.error(
                        "{} upload_id={} phase={} step=finalize_error chunk_number={} rewrite={} | user={}",
                        FileUploadConstants.LOG_RECEIVE_CHUNK,
                        uploadId,
                        FileUploadConstants.PHASE_RECEIVE_CHUNK,
                        chunkNumber,
                        existedBefore,
                        jwtUsernameLog,
                        e);
                persistTerminalFailure(
                        row,
                        uploadId,
                        request,
                        "UPLOAD_FINALIZE_ERROR",
                        "Failed to finalize chunk: " + e.getMessage());
                throw new BaseException(
                        "Failed to finalize chunk: " + e.getMessage(),
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "UPLOAD_FINALIZE_ERROR",
                        false,
                        false,
                        e);
            }
            streamMs = FileUploadTimingSupport.elapsedMs(streamStartNanos);
        }

        long uploadProgressStartNanos = FileUploadTimingSupport.startNanos();
        FileUpload updatedRow =
                fileUploadChunkMetadataService.afterChunkStored(uploadId, dir, existedBefore);
        long uploadProgressMs = FileUploadTimingSupport.elapsedMs(uploadProgressStartNanos);

        int receivedTotalChunks =
                updatedRow.getReceivedchunks() == null ? 0 : updatedRow.getReceivedchunks();
        int expectedTotalChunks = updatedRow.getTotalchunks() == null ? 0 : updatedRow.getTotalchunks();
        String responseStatus = updatedRow.getStatus();

        long auditMs;
        long auditStartNanos = FileUploadTimingSupport.startNanos();
        try {
            if (receivedTotalChunks == expectedTotalChunks) {
                logChunkAudit(
                        request,
                        eventTypeIdResolver,
                        AuditEventTypeCode.FILE_UPLOAD_ALL_CHUNKS_RECEIVED,
                        updatedRow.getFilename(),
                        chunkNumber,
                        expectedTotalChunks,
                        receivedTotalChunks,
                        uploadId);
            } else if (receivedTotalChunks == 1 || receivedTotalChunks % 10 == 0) {
                logChunkAudit(
                        request,
                        eventTypeIdResolver,
                        AuditEventTypeCode.FILE_UPLOAD_CHUNK_RECEIVED,
                        updatedRow.getFilename(),
                        chunkNumber,
                        expectedTotalChunks,
                        receivedTotalChunks,
                        uploadId);
            }
        } catch (BaseException | DataAccessException e) {
            fileUploadSuccessAuditFailureSupport.handleChunkSuccessAuditFailure(
                    log, uploadId, chunkNumber, updatedRow, request, e);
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

        FileUploadLogSupport.infoWithTiming(
                log,
                FileUploadConstants.LOG_RECEIVE_CHUNK,
                uploadId,
                FileUploadConstants.PHASE_RECEIVE_CHUNK,
                FileUploadConstants.STEP_CHUNK_STORED_ON_DISK,
                "chunk="
                        + FileUploadLogSupport.chunkProgress(receivedTotalChunks, expectedTotalChunks)
                        + " chunk_number="
                        + chunkNumber
                        + " bytes="
                        + written
                        + " rewrite="
                        + existedBefore
                        + " status="
                        + responseStatus,
                timing,
                jwtUsernameLog);

        return FileUploadChunkReceivedResponse.builder()
                .uploadId(uploadId)
                .chunkNumber(chunkNumber)
                .chunksReceived(receivedTotalChunks)
                .totalChunks(expectedTotalChunks)
                .status(responseStatus)
                .build();
    }

    private void logChunkAudit(
            HttpServletRequest httpRequest,
            EventTypeIdResolver eventTypeIdResolver,
            AuditEventTypeCode code,
            String filename,
            int chunkNumber,
            int expectedTotalChunks,
            int receivedTotalChunks,
            String uploadId) {
        int eventTypeId = requireConfiguredAuditEventType(eventTypeIdResolver, code);
        final String filenameValue = Optional.ofNullable(filename).orElse("");
        final String chunkNumberValue = String.valueOf(chunkNumber);
        final String expectedTotalChunksValue = String.valueOf(expectedTotalChunks);
        final String receivedTotalChunksValue = String.valueOf(receivedTotalChunks);

        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("filename", filenameValue);
        placeholders.put("chunknumber", chunkNumberValue);
        placeholders.put("totalchunksexpected", expectedTotalChunksValue);
        placeholders.put("uploadid", uploadId);
        placeholders.putAll(
                code == AuditEventTypeCode.FILE_UPLOAD_ALL_CHUNKS_RECEIVED
                        ? Map.of("totalchunksreceived", receivedTotalChunksValue)
                        : Collections.emptyMap());

        String message = eventTypeIdResolver.renderAuditMessage(code, placeholders);
        AuditLog audit = new AuditLog();
        audit.setEventtype(eventTypeId);
        audit.setActor(resolveAuditActorFromJwt());
        String clientIp = ClientIpResolver.resolve(httpRequest);
        audit.setSourceip(StringUtils.hasText(clientIp) ? clientIp : null);
        audit.setMessage(message);
        auditLogService.logAuditEvent(audit);
    }

    private static int requireConfiguredAuditEventType(EventTypeIdResolver resolver, AuditEventTypeCode code) {
        try {
            return resolver.requireId(code);
        } catch (IllegalArgumentException ex) {
            throw new BaseException(
                    "Audit event type not configured in event_type: " + code.code(),
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "AUDIT_EVENT_TYPE_NOT_CONFIGURED",
                    ex);
        }
    }

    private void persistTerminalFailure(
            FileUpload row, String uploadId, HttpServletRequest request, String errorCode, String detail) {
        String ip = ClientIpResolver.resolve(request);
        fileUploadReceiveFailurePersistence.persist(
                new FileUploadReceiveFailedEvent(
                        uploadId,
                        errorCode == null ? "" : errorCode,
                        truncateDetail(detail),
                        resolveAuditActorFromJwt(),
                        StringUtils.hasText(ip) ? ip : null,
                        row.getFilename(),
                        row.getFilesizebytes(),
                        FileUploadFailurePhase.CHUNK_RECEIVE));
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

    private static long computeExpectedChunkSize(
            int chunkNumber, int totalChunks, long fileSizeBytes, long chunkSizeBytes) {
        if (chunkNumber < totalChunks) {
            return chunkSizeBytes;
        }
        return fileSizeBytes - (long) (totalChunks - 1) * chunkSizeBytes;
    }
}
