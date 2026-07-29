package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.service.ProxyCallAuditService;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProxyCallAuditServiceImpl implements ProxyCallAuditService {

    private static final String PROXY_CALL_INITIATED = "PROXY_CALL_INITIATED";
    private static final String PROXY_CALL_FAILED = "PROXY_CALL_FAILED";
    private static final String PROXY_CALL_SUCCESS = "PROXY_CALL_SUCCESS";

    private final AuditLogService auditLogService;
    private final EventTypeIdResolver eventTypeIdResolver;

    @Override
    public void logInitiated(
            HttpServletRequest request,
            String serviceOrDomain,
            String targetPath,
            String queryString,
            String httpMethod,
            String userSubject
    ) {
        persist(
                PROXY_CALL_INITIATED,
                request,
                serviceOrDomain,
                targetPath,
                queryString,
                httpMethod,
                userSubject,
                null,
                null
        );
    }

    @Override
    public void logSuccess(
            HttpServletRequest request,
            String serviceOrDomain,
            String targetPath,
            String queryString,
            String httpMethod,
            String userSubject,
            int responseStatus
    ) {
        persist(
                PROXY_CALL_SUCCESS,
                request,
                serviceOrDomain,
                targetPath,
                queryString,
                httpMethod,
                userSubject,
                responseStatus,
                null
        );
    }

    @Override
    public void logFailed(
            HttpServletRequest request,
            String serviceOrDomain,
            String targetPath,
            String queryString,
            String httpMethod,
            String userSubject,
            Integer responseStatus,
            String detail
    ) {
        persist(
                PROXY_CALL_FAILED,
                request,
                serviceOrDomain,
                targetPath,
                queryString,
                httpMethod,
                userSubject,
                responseStatus,
                detail
        );
    }

    private void persist(
            String eventTypeCode,
            HttpServletRequest request,
            String serviceOrDomain,
            String targetPath,
            String queryString,
            String httpMethod,
            String userSubject,
            Integer responseStatus,
            String detail
    ) {
        try {
            int eventTypeId = eventTypeIdResolver.requireId(eventTypeCode);
            String message = eventTypeIdResolver.renderAuditMessage(eventTypeCode, Map.of(
                    "serviceOrDomain", safeToken(serviceOrDomain),
                    "targetPath", safeToken(targetPath),
                    "queryString", StringUtils.hasText(queryString) ? safeToken(queryString) : "n/a",
                    "httpMethod", safeToken(httpMethod),
                    "responseStatus", responseStatus != null ? String.valueOf(responseStatus) : "n/a",
                    "detail", StringUtils.hasText(detail) ? safeToken(detail) : ""));
            log.info("eventTypeKey=\"{}\" {}", eventTypeCode, message);
            AuditLog row = new AuditLog();
            row.setEventtype(eventTypeId);
            row.setActor(StringUtils.hasText(userSubject) ? userSubject : null);
            String clientIp = request != null ? ClientIpResolver.resolve(request) : null;
            row.setSourceip(StringUtils.hasText(clientIp) ? clientIp : null);
            row.setMessage(message);
            auditLogService.logAuditEvent(row);
        } catch (Exception e) {
            log.warn("Failed to persist proxy audit eventTypeKey=\"{}\"", eventTypeCode, e);
        }
    }

    private static String safeToken(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\"", "'");
    }
}
