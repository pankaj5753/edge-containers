package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.constants.JwtAuthenticationConstants;
import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.service.JwtAuthenticationAuditService;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class JwtAuthenticationAuditServiceImpl implements JwtAuthenticationAuditService {

    private final AuditLogService auditLogService;
    private final EventTypeIdResolver eventTypeIdResolver;

    @Override
    public void logBearerValidationFailed(HttpServletRequest request, String failureReason, String userName) {
        String path = request.getRequestURI();
        String pathPart = path == null ? "" : path;
        String ip = ClientIpResolver.resolve(request);
        try {
            int eventTypeId =
                    requireConfiguredAuditEventType(
                            eventTypeIdResolver, AuditEventTypeCode.JWT_TOKEN_VALIDATION_FAILED);
            String message =
                    eventTypeIdResolver.renderAuditMessage(
                            AuditEventTypeCode.JWT_TOKEN_VALIDATION_FAILED,
                            Map.of(
                                    JwtAuthenticationConstants.JwtAuditMessagePlaceholder.REQUEST_PATH,
                                    safeToken(pathPart),
                                    JwtAuthenticationConstants.JwtAuditMessagePlaceholder.FAILURE_REASON,
                                    safeToken(failureReason),
                                    JwtAuthenticationConstants.JwtAuditMessagePlaceholder.HTTP_STATUS,
                                    String.valueOf(HttpStatus.UNAUTHORIZED.value())));
            AuditLog row = new AuditLog();
            row.setEventtype(eventTypeId);
            row.setActor(StringUtils.hasText(userName) ? userName : null);
            row.setSourceip(StringUtils.hasText(ip) ? ip : null);
            row.setMessage(message);
            auditLogService.logAuditEvent(row);
        } catch (Exception e) {
            log.warn(JwtAuthenticationConstants.JwtAuditPersistWarn.BEARER_FAILURE, failureReason, e);
        }
    }

    @Override
    public void logBearerValidationSuccess(String sourceIp, String requestPath, String userName) {
        String pathPart = requestPath != null ? requestPath : "";
        try {
            int eventTypeId =
                    requireConfiguredAuditEventType(
                            eventTypeIdResolver, AuditEventTypeCode.JWT_TOKEN_VALIDATION_SUCCESS);
            String message =
                    eventTypeIdResolver.renderAuditMessage(
                            AuditEventTypeCode.JWT_TOKEN_VALIDATION_SUCCESS,
                            Map.of(
                                    JwtAuthenticationConstants.JwtAuditMessagePlaceholder.REQUEST_PATH,
                                    safeToken(pathPart)));
            AuditLog row = new AuditLog();
            row.setEventtype(eventTypeId);
            row.setActor(StringUtils.hasText(userName) ? userName : null);
            row.setSourceip(StringUtils.hasText(sourceIp) ? sourceIp : null);
            row.setMessage(message);
            auditLogService.logAuditEvent(row);
        } catch (Exception e) {
            log.warn(JwtAuthenticationConstants.JwtAuditPersistWarn.BEARER_SUCCESS, userName, e);
        }
    }

    @Override
    public void logPermittedPathSkipped(HttpServletRequest request) {
        String path = request.getRequestURI();
        String pathPart = path == null ? "" : path;
        String ip = ClientIpResolver.resolve(request);
        try {
            int eventTypeId =
                    requireConfiguredAuditEventType(
                            eventTypeIdResolver, AuditEventTypeCode.JWT_TOKEN_VALIDATION_SKIPPED);
            String message =
                    eventTypeIdResolver.renderAuditMessage(
                            AuditEventTypeCode.JWT_TOKEN_VALIDATION_SKIPPED,
                            Map.of(
                                    JwtAuthenticationConstants.JwtAuditMessagePlaceholder.REQUEST_PATH,
                                    safeToken(pathPart)));
            AuditLog row = new AuditLog();
            row.setEventtype(eventTypeId);
            row.setActor(null); //No actor for skipped paths as there is no JWT token.
            row.setSourceip(StringUtils.hasText(ip) ? ip : null);
            row.setMessage(message);
            auditLogService.logAuditEvent(row);
        } catch (Exception e) {
            log.warn(JwtAuthenticationConstants.JwtAuditPersistWarn.SKIPPED_PATH, pathPart, e);
        }
    }

    private static int requireConfiguredAuditEventType(
            EventTypeIdResolver resolver, AuditEventTypeCode code) {
        try {
            return resolver.requireId(code);
        } catch (IllegalArgumentException ex) {
            throw new BaseException(
                    JwtAuthenticationConstants.JwtAuditConfiguration.EVENT_TYPE_NOT_CONFIGURED_MESSAGE_PREFIX
                            + code.code(),
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    JwtAuthenticationConstants.JwtAuditConfiguration.AUDIT_EVENT_TYPE_NOT_CONFIGURED_CODE,
                    ex);
        }
    }

    private static String safeToken(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\"", "'");
    }
}
