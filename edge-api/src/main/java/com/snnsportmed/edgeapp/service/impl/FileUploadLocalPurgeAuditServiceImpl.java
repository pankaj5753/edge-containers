package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.constants.FileUploadPurgeConstants;
import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.service.FileUploadLocalPurgeAuditService;
import com.snnsportmed.edgeapp.upload.FileUploadPurgeRunSummary;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class FileUploadLocalPurgeAuditServiceImpl implements FileUploadLocalPurgeAuditService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadLocalPurgeAuditServiceImpl.class);
    private static final int ERROR_DETAIL_MAX_LEN = 512;

    private final AuditLogService auditLogService;
    private final EventTypeIdResolver eventTypeIdResolver;

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordPurgeRunCompleted(FileUploadPurgeRunSummary summary, Instant cutoff, int retentionDays) {
        try {
            int eventTypeId =
                    requireEventTypeId(eventTypeIdResolver, AuditEventTypeCode.FILE_UPLOAD_LOCAL_PURGE_COMPLETED);
            Map<String, String> placeholders = new LinkedHashMap<>();
            placeholders.put("dry_run", String.valueOf(summary.dryRun()));
            placeholders.put("retention_days", String.valueOf(retentionDays));
            placeholders.put("cutoff", cutoff.toString());
            placeholders.put("scanned", String.valueOf(summary.scanned()));
            placeholders.put("files_deleted", String.valueOf(summary.filesDeleted()));
            placeholders.put("chunks_deleted", String.valueOf(summary.chunksDeleted()));
            placeholders.put("bytes_reclaimed", String.valueOf(summary.bytesReclaimed()));
            placeholders.put("skipped", String.valueOf(summary.skipped()));
            placeholders.put("errors", String.valueOf(summary.errors()));
            placeholders.put("duration_ms", String.valueOf(summary.durationMs()));
            String message =
                    eventTypeIdResolver.renderAuditMessage(
                            AuditEventTypeCode.FILE_UPLOAD_LOCAL_PURGE_COMPLETED, placeholders);
            writeAuditRow(eventTypeId, message);
        } catch (Exception e) {
            log.warn(
                    "{} audit_persist_failed event={} detail={}",
                    FileUploadPurgeConstants.LOG_UPLOAD_PURGE,
                    AuditEventTypeCode.FILE_UPLOAD_LOCAL_PURGE_COMPLETED.code(),
                    e.getMessage(),
                    e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordPurgeRunFailed(String detail) {
        try {
            int eventTypeId =
                    requireEventTypeId(eventTypeIdResolver, AuditEventTypeCode.FILE_UPLOAD_LOCAL_PURGE_FAILED);
            String message =
                    eventTypeIdResolver.renderAuditMessage(
                            AuditEventTypeCode.FILE_UPLOAD_LOCAL_PURGE_FAILED,
                            Map.of("detail", truncateDetail(detail)));
            writeAuditRow(eventTypeId, message);
        } catch (Exception e) {
            log.warn(
                    "{} audit_persist_failed event={} detail={}",
                    FileUploadPurgeConstants.LOG_UPLOAD_PURGE,
                    AuditEventTypeCode.FILE_UPLOAD_LOCAL_PURGE_FAILED.code(),
                    e.getMessage(),
                    e);
        }
    }

    private void writeAuditRow(int eventTypeId, String message) {
        AuditLog audit = new AuditLog();
        audit.setEventtype(eventTypeId);
        audit.setActor(FileUploadPurgeConstants.PURGE_AUDIT_ACTOR);
        audit.setSourceip(null);
        audit.setMessage(message);
        auditLogService.logAuditEvent(audit);
        log.info(
                "{} audit_ok event_type_id={}",
                FileUploadPurgeConstants.LOG_UPLOAD_PURGE,
                eventTypeId);
    }

    private static int requireEventTypeId(EventTypeIdResolver resolver, AuditEventTypeCode code) {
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

    private static String truncateDetail(String detail) {
        if (!StringUtils.hasText(detail)) {
            return "";
        }
        return detail.length() <= ERROR_DETAIL_MAX_LEN ? detail : detail.substring(0, ERROR_DETAIL_MAX_LEN);
    }
}
