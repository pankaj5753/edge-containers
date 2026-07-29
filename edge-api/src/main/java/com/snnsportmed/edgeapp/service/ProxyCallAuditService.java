package com.snnsportmed.edgeapp.service;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Persists proxy and presigned-download audit events via {@link AuditLogService}.
 */
public interface ProxyCallAuditService {

    void logInitiated(
            HttpServletRequest request,
            String serviceOrDomain,
            String targetPath,
            String queryString,
            String httpMethod,
            String userSubject
    );

    void logSuccess(
            HttpServletRequest request,
            String serviceOrDomain,
            String targetPath,
            String queryString,
            String httpMethod,
            String userSubject,
            int responseStatus
    );

    void logFailed(
            HttpServletRequest request,
            String serviceOrDomain,
            String targetPath,
            String queryString,
            String httpMethod,
            String userSubject,
            Integer responseStatus,
            String detail
    );
}
