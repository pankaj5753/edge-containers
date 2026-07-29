package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.constants.FileUploadTransferConstants;
import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.service.FileUploadCloudTransferAuditService;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class FileUploadCloudTransferAuditServiceImpl implements FileUploadCloudTransferAuditService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadCloudTransferAuditServiceImpl.class);

    private final AuditLogService auditLogService;
    private final EventTypeIdResolver eventTypeIdResolver;

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordTransferCompleted(String uploadId, String filename, String s3Key, String etag) {
        writeAudit(
                AuditEventTypeCode.TRANSFER_COMPLETED,
                Map.of(
                        "uploadid", nullToEmpty(uploadId),
                        "filename", nullToEmpty(filename),
                        "s3_key", nullToEmpty(s3Key),
                        "etag", nullToEmpty(etag)));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordTransferRetry(String uploadId, String filename, int retryCount, String error) {
        writeAudit(
                AuditEventTypeCode.TRANSFER_RETRY,
                Map.of(
                        "uploadid", nullToEmpty(uploadId),
                        "filename", nullToEmpty(filename),
                        "retry_count", String.valueOf(retryCount),
                        "error", truncate(error)));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordTransferFailed(
            String uploadId, String filename, int retryCount, String error, String localPath) {
        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("uploadid", nullToEmpty(uploadId));
        placeholders.put("filename", nullToEmpty(filename));
        placeholders.put("retry_count", String.valueOf(retryCount));
        placeholders.put("error", truncate(error));
        placeholders.put("file_retained", FileUploadTransferConstants.TRANSFER_FAILED_FILE_RETAINED);
        placeholders.put("local_path", nullToEmpty(localPath));
        placeholders.put("action_required", FileUploadTransferConstants.TRANSFER_FAILED_ACTION_REQUIRED);
        writeAudit(AuditEventTypeCode.TRANSFER_FAILED, placeholders);
    }

    private void writeAudit(AuditEventTypeCode code, Map<String, String> placeholders) {
        try {
            int eventTypeId = eventTypeIdResolver.requireId(code);
            String message = eventTypeIdResolver.renderAuditMessage(code, placeholders);
            AuditLog audit = new AuditLog();
            audit.setEventtype(eventTypeId);
            audit.setActor(FileUploadTransferConstants.TRANSFER_AUDIT_ACTOR);
            audit.setSourceip(null);
            audit.setMessage(message);
            auditLogService.logAuditEvent(audit);
            log.info(
                    "{} audit_ok event={} uploadid={}",
                    FileUploadTransferConstants.LOG_UPLOAD_TRANSFER,
                    code.code(),
                    placeholders.get("uploadid"));
        } catch (Exception e) {
            log.warn(
                    "{} audit_persist_failed event={} detail={}",
                    FileUploadTransferConstants.LOG_UPLOAD_TRANSFER,
                    code.code(),
                    e.getMessage(),
                    e);
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String truncate(String detail) {
        if (!StringUtils.hasText(detail)) {
            return "";
        }
        return detail.length() <= FileUploadTransferConstants.LAST_ERROR_MAX_LEN
                ? detail
                : detail.substring(0, FileUploadTransferConstants.LAST_ERROR_MAX_LEN);
    }
}
