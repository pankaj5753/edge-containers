package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.security.JwtUsernameExtractor;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;

/** Shared success audit for single-PUT and chunked complete. */
final class FileUploadSuccessAuditSupport {

    private FileUploadSuccessAuditSupport() {}

    /**
     * Writes success audit after single-PUT or chunked complete stores the final file.
     * <p>
     * 1. Picks {@code FILE_UPLOAD_LOCAL_ONLY} vs {@code FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING} from destination.
     * 2. Renders the audit message template with filename, size, upload id, and hash-verified flag.
     * 3. Persists the audit row with JWT actor and client IP; returns the event type id.
     */
    static int logUploadStoredAudit(
            HttpServletRequest httpRequest,
            EventTypeIdResolver eventTypeIdResolver,
            AuditLogService auditLogService,
            FileUpload row,
            String uploadId,
            boolean hashVerified) {
        AuditEventTypeCode code =
                FileUploadStatus.isLocalOnlyDestination(row.getExternaluploadrequired())
                        ? AuditEventTypeCode.FILE_UPLOAD_LOCAL_ONLY
                        : AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING;
        int eventTypeId = requireAuditEventType(eventTypeIdResolver, code);
        String message =
                eventTypeIdResolver.renderAuditMessage(
                        code,
                        Map.of(
                                "filename",
                                Optional.ofNullable(row.getFilename()).orElse(""),
                                "filesize",
                                String.valueOf(row.getFilesizebytes() == null ? 0L : row.getFilesizebytes()),
                                "uploadid",
                                uploadId,
                                "hash_verified",
                                String.valueOf(hashVerified)));
        persistSuccessAudit(httpRequest, auditLogService, eventTypeId, message);
        return eventTypeId;
    }

    /**
     * Returns the API success message for a stored upload based on external destination.
     * <p>
     * 1. Local-only destinations get the local-only message.
     * 2. PACS destinations get the PACS transfer message.
     * 3. Cloud destinations get the cloud transfer message.
     */
    static String storedSuccessMessage(FileUpload row) {
        Integer ext = row.getExternaluploadrequired();
        if (ext != null && ext == FileUploadStatus.EXTERNAL_UPLOAD_LOCAL_ONLY) {
            return com.snnsportmed.edgeapp.constants.FileUploadConstants.MSG_SUCCESS_SINGLE_STORED_LOCAL_ONLY;
        }
        if (ext != null && ext == FileUploadStatus.EXTERNAL_UPLOAD_PACS) {
            return com.snnsportmed.edgeapp.constants.FileUploadConstants.MSG_SUCCESS_SINGLE_STORED_PACS_TRANSFER;
        }
        return com.snnsportmed.edgeapp.constants.FileUploadConstants.MSG_SUCCESS_SINGLE_STORED_CLOUD_TRANSFER;
    }

    private static int requireAuditEventType(EventTypeIdResolver resolver, AuditEventTypeCode code) {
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

    private static void persistSuccessAudit(
            HttpServletRequest httpRequest, AuditLogService auditLogService, int eventTypeId, String message) {
        AuditLog audit = new AuditLog();
        audit.setEventtype(eventTypeId);
        audit.setActor(resolveAuditActorFromJwt());
        String clientIp = ClientIpResolver.resolve(httpRequest);
        audit.setSourceip(StringUtils.hasText(clientIp) ? clientIp : null);
        audit.setMessage(message);
        auditLogService.logAuditEvent(audit);
    }

    private static String resolveAuditActorFromJwt() {
        Optional<String> jwtUsername = JwtUsernameExtractor.resolveUsernameFromSecurityContext();
        String uploadedBy = jwtUsername.orElse(null);
        return StringUtils.hasText(uploadedBy) ? uploadedBy : null;
    }
}
