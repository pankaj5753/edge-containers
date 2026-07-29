package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.repository.AuditLogRepository;
import com.snnsportmed.edgeapp.service.AuditLogService;
import org.springframework.stereotype.Service;

@Service
public class AuditLogServiceImpl implements AuditLogService {

    private final AuditLogRepository auditLogRepository;

    public AuditLogServiceImpl(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void logAuditEvent(AuditLog auditLog) {
        if (auditLog.getMessage() != null
                && auditLog.getMessage().length() > FileUploadConstants.AUDIT_MESSAGE_MAX_LEN) {
            auditLog.setMessage(
                    auditLog.getMessage().substring(0, FileUploadConstants.AUDIT_MESSAGE_MAX_LEN));
        }
        auditLogRepository.save(auditLog);
    }
}
