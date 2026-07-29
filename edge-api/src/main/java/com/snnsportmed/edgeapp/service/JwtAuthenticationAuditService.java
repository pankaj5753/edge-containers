package com.snnsportmed.edgeapp.service;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Persists JWT authentication audit events (validation success/failure, permitAll paths) via
 * {@link AuditLogService}.
 */
public interface JwtAuthenticationAuditService {

    void logBearerValidationFailed(HttpServletRequest request, String failureReason, String userName);

    void logBearerValidationSuccess(String sourceIp, String requestPath, String userName);

    void logPermittedPathSkipped(HttpServletRequest request);
}
