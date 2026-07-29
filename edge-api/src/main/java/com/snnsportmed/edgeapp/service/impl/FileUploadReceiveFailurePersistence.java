package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadFailurePhase;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.upload.FileUploadReceiveFailedEvent;
import com.snnsportmed.edgeapp.upload.FileUploadTerminalBusinessFailedEvent;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Failure audit and status persistence for file upload terminal errors.
 * <p>
 * Chunk/single receive: {@code FILE_UPLOAD_FAILED} audit only — row status unchanged (via {@link #persist}).
 * Complete/single terminal: {@code status = failed} + audit (via {@link #persistTerminalBusinessFailure} after rollback).
 * {@code FAILED} means terminal for this {@code upload_id} — no further receive/complete on the same id.
 */
@Service
@RequiredArgsConstructor
public class FileUploadReceiveFailurePersistence {

    private static final Logger log = LoggerFactory.getLogger(FileUploadReceiveFailurePersistence.class);

    private final FileUploadRepository fileUploadRepository;
    private final AuditLogService auditLogService;
    private final EventTypeIdResolver eventTypeIdResolver;

    /**
     * Records a terminal receive failure audit in a new transaction (audit only — status unchanged).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void persist(FileUploadReceiveFailedEvent event) {
        try {
            persistPreStoreFailure(event);
        } catch (Exception e) {
            log.error(
                    "{} failed_to_persist_failure_record upload_id={} error_code={} phase={} jwt_username={}",
                    FileUploadConstants.LOG_RECEIVE_UPLOAD,
                    event.uploadId(),
                    event.errorCode(),
                    phaseForLog(event.phase()),
                    FileUploadConstants.jwtUsernameForLog(event.auditActor()),
                    e);
        }
    }

    /**
     * Sets {@code status = failed} and writes {@code FILE_UPLOAD_FAILED} audit after terminal business rollback.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void persistTerminalBusinessFailure(FileUploadTerminalBusinessFailedEvent event) {
        FileUploadFailurePhase phase = event.phase();
        if (phase != FileUploadFailurePhase.COMPLETE && phase != FileUploadFailurePhase.SINGLE_RECEIVE) {
            throw new IllegalArgumentException(
                    "Terminal business failure phase must be complete or single_receive, got: " + phase);
        }
        String logPrefix = logPrefixForTerminalPhase(phase);
        String phaseValue = phase.auditValue();
        String jwtUsernameLog = FileUploadConstants.jwtUsernameForLog(event.auditActor());
        try {
            Optional<FileUpload> loaded = fileUploadRepository.findByUploadid(event.uploadId());
            if (loaded.isEmpty()) {
                log.warn(
                        "{} terminal_failure_persist_skip_no_row upload_id={} error_code={} phase={} jwt_username={}",
                        logPrefix,
                        event.uploadId(),
                        event.errorCode(),
                        phaseValue,
                        jwtUsernameLog);
                return;
            }
            FileUpload row = loaded.get();
            if (FileUploadStatus.FAILED.asDb().equals(row.getStatus())) {
                log.info(
                        "{} terminal_failure_persist_skip_already_failed upload_id={} error_code={} phase={} jwt_username={}",
                        logPrefix,
                        event.uploadId(),
                        event.errorCode(),
                        phaseValue,
                        jwtUsernameLog);
                return;
            }
            row.setStatus(FileUploadStatus.FAILED.asDb());
            fileUploadRepository.save(row);

            writeFailureAudit(
                    event.uploadId(),
                    event.errorCode(),
                    event.errorDetail(),
                    event.auditActor(),
                    event.sourceIp(),
                    event.filename(),
                    event.fileSizeBytes(),
                    phase,
                    logPrefix);

            log.info(
                    "{} terminal_failure_persisted upload_id={} error_code={} phase={} new_status=failed audit_event=FILE_UPLOAD_FAILED jwt_username={}",
                    logPrefix,
                    event.uploadId(),
                    event.errorCode(),
                    phaseValue,
                    jwtUsernameLog);
        } catch (Exception e) {
            log.error(
                    "{} terminal_failure_persist_failed upload_id={} error_code={} phase={} jwt_username={} detail={}",
                    logPrefix,
                    event.uploadId(),
                    event.errorCode(),
                    phaseValue,
                    jwtUsernameLog,
                    e.getMessage(),
                    e);
        }
    }

    private static String logPrefixForTerminalPhase(FileUploadFailurePhase phase) {
        return phase == FileUploadFailurePhase.COMPLETE
                ? FileUploadConstants.LOG_COMPLETE_UPLOAD
                : FileUploadConstants.LOG_RECEIVE_UPLOAD;
    }

    /**
     * Writes compensating chunk audit after chunk bytes and DB progress were already stored.
     * Uses {@code FILE_UPLOAD_CHUNK_AUDIT_FAILED} — not {@code FILE_UPLOAD_FAILED}.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void persistChunkSuccessAuditFailure(
            String uploadId, int chunkNumber, String filename, String auditActor, String sourceIp) {
        try {
            persistChunkSuccessAuditFailureInternal(uploadId, chunkNumber, filename, auditActor, sourceIp);
        } catch (Exception e) {
            log.error(
                    "{} failed_to_persist_chunk_success_audit_failure upload_id={} chunk_number={} jwt_username={}",
                    FileUploadConstants.LOG_RECEIVE_CHUNK,
                    uploadId,
                    chunkNumber,
                    FileUploadConstants.jwtUsernameForLog(auditActor),
                    e);
        }
    }

    /**
     * Writes compensating stored-success audit after final file and DB status were already saved.
     * Uses {@code FILE_UPLOAD_COMPLETE_AUDIT_FAILED}. Allows {@code transfer_pending} and {@code local_only}.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void persistStoredSuccessAuditFailure(
            String uploadId, String filename, Long fileSizeBytes, String auditActor, String sourceIp) {
        try {
            persistStoredSuccessAuditFailureInternal(uploadId, filename, fileSizeBytes, auditActor, sourceIp);
        } catch (Exception e) {
            log.error(
                    "{} failed_to_persist_stored_success_audit_failure upload_id={} jwt_username={}",
                    FileUploadConstants.LOG_RECEIVE_UPLOAD,
                    uploadId,
                    FileUploadConstants.jwtUsernameForLog(auditActor),
                    e);
        }
    }

    private void persistPreStoreFailure(FileUploadReceiveFailedEvent event) {
        String jwtUsernameLog = FileUploadConstants.jwtUsernameForLog(event.auditActor());
        Optional<FileUpload> loaded = fileUploadRepository.findByUploadid(event.uploadId());
        if (loaded.isEmpty()) {
            log.warn(
                    "{} receive_failure_skip_no_row upload_id={} jwt_username={}",
                    FileUploadConstants.LOG_RECEIVE_UPLOAD,
                    event.uploadId(),
                    jwtUsernameLog);
            return;
        }
        FileUpload row = loaded.get();
        String st = row.getStatus();
        if (FileUploadStatus.isFileStatusNotEligibleToProcess(st)) {
            log.warn(
                    "{} receive_failure_skip_not_eligible upload_id={} status={} jwt_username={}",
                    FileUploadConstants.LOG_RECEIVE_UPLOAD,
                    event.uploadId(),
                    st,
                    jwtUsernameLog);
            return;
        }
        if (FileUploadStatus.RECEIVED.asDb().equals(st)) {
            log.warn(
                    "{} receive_failure_skip_already_received upload_id={} jwt_username={}",
                    FileUploadConstants.LOG_RECEIVE_UPLOAD,
                    event.uploadId(),
                    jwtUsernameLog);
            return;
        }
        if (row.getReceivedat() != null) {
            log.warn(
                    "{} receive_failure_skip_already_received_at upload_id={} jwt_username={}",
                    FileUploadConstants.LOG_RECEIVE_UPLOAD,
                    event.uploadId(),
                    jwtUsernameLog);
            return;
        }

        writeFailureAudit(
                event.uploadId(),
                event.errorCode(),
                event.errorDetail(),
                event.auditActor(),
                event.sourceIp(),
                event.filename(),
                event.fileSizeBytes(),
                event.phase(),
                FileUploadConstants.LOG_RECEIVE_UPLOAD);
    }

    private void persistChunkSuccessAuditFailureInternal(
            String uploadId, int chunkNumber, String filename, String auditActor, String sourceIp) {
        String jwtUsernameLog = FileUploadConstants.jwtUsernameForLog(auditActor);
        Optional<FileUpload> loaded = fileUploadRepository.findByUploadid(uploadId);
        if (loaded.isEmpty()) {
            log.warn(
                    "{} chunk_success_audit_failure_skip_no_row upload_id={} jwt_username={}",
                    FileUploadConstants.LOG_RECEIVE_CHUNK,
                    uploadId,
                    jwtUsernameLog);
            return;
        }
        FileUpload row = loaded.get();
        String st = row.getStatus();
        if (FileUploadStatus.isFileStatusNotEligibleToProcess(st)) {
            log.warn(
                    "{} chunk_success_audit_failure_skip_not_eligible upload_id={} status={} jwt_username={}",
                    FileUploadConstants.LOG_RECEIVE_CHUNK,
                    uploadId,
                    st,
                    jwtUsernameLog);
            return;
        }

        int eventTypeId;
        try {
            eventTypeId = eventTypeIdResolver.requireId(AuditEventTypeCode.FILE_UPLOAD_CHUNK_AUDIT_FAILED);
        } catch (IllegalArgumentException ex) {
            log.error(
                    "{} audit_event_type_missing FILE_UPLOAD_CHUNK_AUDIT_FAILED upload_id={} jwt_username={}",
                    FileUploadConstants.LOG_RECEIVE_CHUNK,
                    uploadId,
                    jwtUsernameLog,
                    ex);
            return;
        }

        String message =
                eventTypeIdResolver.renderAuditMessage(
                        AuditEventTypeCode.FILE_UPLOAD_CHUNK_AUDIT_FAILED,
                        Map.of(
                                "uploadid",
                                uploadId,
                                "filename",
                                Optional.ofNullable(filename).orElse(""),
                                "chunknumber",
                                String.valueOf(chunkNumber)));

        writeCompensatingAudit(eventTypeId, auditActor, sourceIp, message);

        log.info(
                "{} chunk_success_audit_failure_persisted upload_id={} chunk_number={} audit_event_type_id={} jwt_username={}",
                FileUploadConstants.LOG_RECEIVE_CHUNK,
                uploadId,
                chunkNumber,
                eventTypeId,
                jwtUsernameLog);
    }

    private void persistStoredSuccessAuditFailureInternal(
            String uploadId, String filename, Long fileSizeBytes, String auditActor, String sourceIp) {
        String jwtUsernameLog = FileUploadConstants.jwtUsernameForLog(auditActor);
        Optional<FileUpload> loaded = fileUploadRepository.findByUploadid(uploadId);
        if (loaded.isEmpty()) {
            log.warn(
                    "{} stored_success_audit_failure_skip_no_row upload_id={} jwt_username={}",
                    FileUploadConstants.LOG_RECEIVE_UPLOAD,
                    uploadId,
                    jwtUsernameLog);
            return;
        }

        int eventTypeId;
        try {
            eventTypeId = eventTypeIdResolver.requireId(AuditEventTypeCode.FILE_UPLOAD_COMPLETE_AUDIT_FAILED);
        } catch (IllegalArgumentException ex) {
            log.error(
                    "{} audit_event_type_missing FILE_UPLOAD_COMPLETE_AUDIT_FAILED upload_id={} jwt_username={}",
                    FileUploadConstants.LOG_RECEIVE_UPLOAD,
                    uploadId,
                    jwtUsernameLog,
                    ex);
            return;
        }

        String message =
                eventTypeIdResolver.renderAuditMessage(
                        AuditEventTypeCode.FILE_UPLOAD_COMPLETE_AUDIT_FAILED,
                        Map.of(
                                "uploadid",
                                uploadId,
                                "filename",
                                Optional.ofNullable(filename).orElse(""),
                                "filesize",
                                String.valueOf(fileSizeBytes == null ? 0L : fileSizeBytes)));

        writeCompensatingAudit(eventTypeId, auditActor, sourceIp, message);

        log.info(
                "{} stored_success_audit_failure_persisted upload_id={} audit_event_type_id={} jwt_username={}",
                FileUploadConstants.LOG_RECEIVE_UPLOAD,
                uploadId,
                eventTypeId,
                jwtUsernameLog);
    }

    private void writeCompensatingAudit(int eventTypeId, String auditActor, String sourceIp, String message) {
        AuditLog audit = new AuditLog();
        audit.setEventtype(eventTypeId);
        audit.setActor(StringUtils.hasText(auditActor) ? auditActor : null);
        audit.setSourceip(StringUtils.hasText(sourceIp) ? sourceIp : null);
        audit.setMessage(message);
        auditLogService.logAuditEvent(audit);
    }

    private void writeFailureAudit(
            String uploadId,
            String errorCode,
            String errorDetail,
            String auditActor,
            String sourceIp,
            String filename,
            Long fileSizeBytes,
            FileUploadFailurePhase phase,
            String logPrefix) {
        String jwtUsernameLog = FileUploadConstants.jwtUsernameForLog(auditActor);
        String phaseValue = requirePhaseValue(phase);

        int eventTypeId;
        try {
            eventTypeId = eventTypeIdResolver.requireId(AuditEventTypeCode.FILE_UPLOAD_FAILED);
        } catch (IllegalArgumentException ex) {
            log.error(
                    "{} audit_event_type_missing FILE_UPLOAD_FAILED upload_id={} jwt_username={}",
                    logPrefix,
                    uploadId,
                    jwtUsernameLog,
                    ex);
            return;
        }

        String message =
                eventTypeIdResolver.renderAuditMessage(
                        AuditEventTypeCode.FILE_UPLOAD_FAILED,
                        Map.of(
                                "filename",
                                Optional.ofNullable(filename).orElse(""),
                                "filesize",
                                String.valueOf(fileSizeBytes == null ? 0L : fileSizeBytes),
                                "uploadid",
                                uploadId,
                                "phase",
                                phaseValue,
                                "error_code",
                                Optional.ofNullable(errorCode).orElse(""),
                                "error_detail",
                                Optional.ofNullable(errorDetail).orElse("")));

        AuditLog audit = new AuditLog();
        audit.setEventtype(eventTypeId);
        audit.setActor(StringUtils.hasText(auditActor) ? auditActor : null);
        audit.setSourceip(StringUtils.hasText(sourceIp) ? sourceIp : null);
        audit.setMessage(message);
        auditLogService.logAuditEvent(audit);

        log.info(
                "{} receive_failure_persisted upload_id={} error_code={} phase={} audit_event_type_id={} jwt_username={}",
                logPrefix,
                uploadId,
                errorCode,
                phaseValue,
                eventTypeId,
                jwtUsernameLog);
    }

    private static String requirePhaseValue(FileUploadFailurePhase phase) {
        if (phase == null || !StringUtils.hasText(phase.auditValue())) {
            throw new IllegalArgumentException("FILE_UPLOAD_FAILED audit requires non-blank phase");
        }
        return phase.auditValue();
    }

    private static String phaseForLog(FileUploadFailurePhase phase) {
        return phase == null ? "-" : phase.auditValue();
    }
}
