package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.entity.AuditLog;

public interface AuditLogService {

    /**
     * Writes the audit row to the database.
     */
    void logAuditEvent(AuditLog auditLog);
}
