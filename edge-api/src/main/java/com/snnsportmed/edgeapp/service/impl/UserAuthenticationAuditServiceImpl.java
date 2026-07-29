package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.audit.EventTypeIdLookup;
import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.service.UserAuthenticationAuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserAuthenticationAuditServiceImpl implements UserAuthenticationAuditService {

    private final AuditLogService auditLogService;
    private final EventTypeIdResolver eventTypeIdResolver;

    @Override
    public void record(String username, String clientIp, String outcome) {
        String user = username == null ? "" : username;
        String ip = clientIp == null ? "" : clientIp;
        log.info("timestamp=\"{}\" username=\"{}\" ip=\"{}\" outcome=\"{}\"",
                Instant.now(), user, ip, outcome);
        try {
            AuditEventTypeCode code = resolveOutcomeEventCode(outcome);
            Map<String, String> placeholders = placeholdersForOutcome(user, outcome);
            persistAuthAudit(ip, null, code, placeholders);
        } catch (Exception e) {
            log.warn("Failed to persist auth audit for outcome=\"{}\" user=\"{}\"", outcome, user, e);
        }
    }

    @Override
    public void recordMfaCodeSent(String username, String clientIp, String mfaMethod, boolean resend) {
        String user = username == null ? "" : username;
        String ip = clientIp == null ? "" : clientIp;
        String method = mfaMethod == null ? "" : mfaMethod;
        log.info(
                "timestamp=\"{}\" username=\"{}\" ip=\"{}\" outcome=\"USER_AUTH_MFA_CODE_SENT\" mfaMethod=\"{}\" resend=\"{}\"",
                Instant.now(), user, ip, method, resend);
        try {
            persistAuthAudit(
                    ip,
                    null,
                    AuditEventTypeCode.USER_AUTH_MFA_CODE_SENT,
                    Map.of(
                            "username", user,
                            "mfa_method", method,
                            "resend", Boolean.toString(resend)));
        } catch (Exception e) {
            log.warn("Failed to persist MFA code sent audit for user=\"{}\" resend={}", user, resend, e);
        }
    }

    @Override
    public void recordTokenRefresh(
            String actorUsername,
            String auditUser,
            String clientIdentifier,
            String clientIp,
            boolean success,
            String errorCodeOrNull) {
        String actor = actorUsername == null ? "" : actorUsername;
        String user = auditUser == null ? "" : auditUser;
        String cid = clientIdentifier == null ? "" : clientIdentifier;
        String ip = clientIp == null ? "" : clientIp;
        String err = errorCodeOrNull == null ? "" : errorCodeOrNull;
        String outcome = success ? "TOKEN_REFRESH_SUCCESS" : "TOKEN_REFRESH_FAILED";
        log.info(
                "timestamp=\"{}\" actor=\"{}\" client_identifier=\"{}\" ip=\"{}\" outcome=\"{}\" error_code=\"{}\"",
                Instant.now(), actor, cid, ip, outcome, err);
        try {
            AuditEventTypeCode code = success
                    ? AuditEventTypeCode.USER_TOKEN_REFRESH_SUCCESS
                    : AuditEventTypeCode.USER_TOKEN_REFRESH_FAILED;
            Map<String, String> placeholders = success
                    ? Map.of(
                            "user", formatRefreshUser(user),
                            "client_identifier", formatQuotedClientIdentifier(cid))
                    : refreshFailurePlaceholders(cid, err);
            persistAuthAudit(ip, StringUtils.hasText(actor) ? actor : null, code, placeholders);
        } catch (Exception e) {
            log.warn("Failed to persist user token refresh audit success={} client_identifier=\"{}\"", success, cid, e);
        }
    }

    @Override
    public void recordAuthenticationSuccess(String username, String clientIp) {
        String user = username == null ? "" : username;
        String ip = clientIp == null ? "" : clientIp;
        log.info("timestamp=\"{}\" username=\"{}\" ip=\"{}\" outcome=\"{}\"",
                Instant.now(), user, ip, UserAuthenticationAuditService.OUTCOME_AUTH_SUCCESS);
        try {
            persistAuthAudit(
                    ip,
                    null,
                    AuditEventTypeCode.USER_AUTH_SUCCESS,
                    Map.of("username", user));
        } catch (Exception e) {
            log.warn("Failed to persist successful auth audit for user=\"{}\"", user, e);
        }
    }

    private void persistAuthAudit(
            String clientIp,
            String actor,
            AuditEventTypeCode code,
            Map<String, String> placeholders) {
        int eventTypeId = eventTypeIdResolver.requireId(code);
        AuditLog row = new AuditLog();
        row.setEventtype(eventTypeId);
        row.setActor(actor);
        row.setSourceip(StringUtils.hasText(clientIp) ? clientIp : null);
        row.setMessage(eventTypeIdResolver.renderAuditMessage(code, placeholders));
        auditLogService.logAuditEvent(row);
    }

    static AuditEventTypeCode resolveOutcomeEventCode(String outcome) {
        if (UserAuthenticationAuditService.OUTCOME_AUTH_INITIATED.equals(outcome)) {
            return AuditEventTypeCode.USER_AUTH_INITIATED;
        }
        if (UserAuthenticationAuditService.OUTCOME_AUTH_SUCCESS.equals(outcome)) {
            return AuditEventTypeCode.USER_AUTH_SUCCESS;
        }
        if (UserAuthenticationAuditService.OUTCOME_MFA_REQUIRED.equals(outcome)) {
            return AuditEventTypeCode.USER_AUTH_MFA_REQUIRED;
        }
        return AuditEventTypeCode.USER_AUTH_FAILED;
    }

    static Map<String, String> placeholdersForOutcome(String username, String rawOutcome) {
        AuditEventTypeCode code = resolveOutcomeEventCode(rawOutcome);
        if (code == AuditEventTypeCode.USER_AUTH_FAILED) {
            FailureAuditDetails d = FailureAuditDetails.from(rawOutcome);
            return Map.of(
                    "username", username == null ? "" : username,
                    "status", d.status(),
                    "error", d.error());
        }
        return Map.of("username", username == null ? "" : username);
    }

    static Map<String, String> refreshFailurePlaceholders(String clientIdentifier, String errorCodeOrNull) {
        RefreshFailureAuditDetails d = RefreshFailureAuditDetails.from(errorCodeOrNull);
        return Map.of(
                "client_identifier", formatQuotedClientIdentifier(clientIdentifier),
                "status", d.status(),
                "error", d.error());
    }

    static String formatRefreshUser(String userValue) {
        return StringUtils.hasText(userValue) ? userValue.trim().replace("\"", "'") : "n/a";
    }

    static String formatQuotedClientIdentifier(String clientIdentifier) {
        String cid = StringUtils.hasText(clientIdentifier)
                ? clientIdentifier.trim().replace("\"", "'")
                : "";
        return "'" + cid + "'";
    }

    static String renderAuthAuditMessage(
            EventTypeIdLookup lookup, AuditEventTypeCode code, Map<String, String> placeholders) {
        return lookup.renderAuditMessage(code, placeholders);
    }

    private record FailureAuditDetails(String status, String error) {
        static FailureAuditDetails from(String rawOutcome) {
            if (rawOutcome == null) {
                return new FailureAuditDetails("", "");
            }
            return switch (rawOutcome) {
                case UserAuthenticationAuditService.OUTCOME_FAILURE_INVALID_CREDENTIALS ->
                        new FailureAuditDetails("401 Unauthorized", "INVALID_CREDENTIALS");
                case UserAuthenticationAuditService.OUTCOME_FAILURE_AUTH_SERVICE_ERROR ->
                        new FailureAuditDetails("503 Service Unavailable", "AUTH_SERVICE_UNAVAILABLE");
                case UserAuthenticationAuditService.OUTCOME_FAILURE_MISSING_CREDENTIALS ->
                        new FailureAuditDetails("400 Bad Request", "INVALID_REQUEST");
                case UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_SESSION_EXPIRED ->
                        new FailureAuditDetails("401 Unauthorized", "SESSION_EXPIRED");
                case UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_INVALID_METHOD ->
                        new FailureAuditDetails("400 Bad Request", "INVALID_MFA_METHOD");
                case UserAuthenticationAuditService.OUTCOME_FAILURE_NO_ACTIVE_CHALLENGE ->
                        new FailureAuditDetails("400 Bad Request", "NO_ACTIVE_CHALLENGE");
                case UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_DELIVERY ->
                        new FailureAuditDetails("422 Unprocessable Entity", "MFA_DELIVERY_FAILED");
                case UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_RESEND_RATE_LIMITED ->
                        new FailureAuditDetails("429 Too Many Requests", "TOO_MANY_REQUESTS");
                case UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_LOCKED ->
                        new FailureAuditDetails("423 Locked", "MFA_LOCKED");
                case UserAuthenticationAuditService.OUTCOME_FAILURE_INVALID_MFA_CODE ->
                        new FailureAuditDetails("401 Unauthorized", "INVALID_MFA_CODE");
                default ->
                        new FailureAuditDetails("500 Internal Server Error", rawOutcome.startsWith("FAILURE_")
                                ? rawOutcome.substring("FAILURE_".length())
                                : rawOutcome);
            };
        }
    }

    private record RefreshFailureAuditDetails(String status, String error) {
        static RefreshFailureAuditDetails from(String rawErrorCode) {
            if (!StringUtils.hasText(rawErrorCode)) {
                return new RefreshFailureAuditDetails("500 Internal Server Error", "UNKNOWN");
            }
            return switch (rawErrorCode.trim()) {
                case "MISSING_REFRESH_TOKEN", "MISSING_CLIENT_IDENTIFIER", "INVALID_CLIENT" ->
                        new RefreshFailureAuditDetails("400 Bad Request", rawErrorCode.trim());
                case "TOKEN_EXPIRED" ->
                        new RefreshFailureAuditDetails("401 Unauthorized", rawErrorCode.trim());
                case "AUTH_SERVICE_UNAVAILABLE" ->
                        new RefreshFailureAuditDetails("503 Service Unavailable", rawErrorCode.trim());
                default ->
                        new RefreshFailureAuditDetails("500 Internal Server Error", rawErrorCode.trim());
            };
        }
    }
}
