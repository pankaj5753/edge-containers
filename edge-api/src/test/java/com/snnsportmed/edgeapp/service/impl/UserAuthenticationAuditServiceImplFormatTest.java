package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.audit.EventTypeIdLookup;
import com.snnsportmed.edgeapp.service.UserAuthenticationAuditService;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class UserAuthenticationAuditServiceImplFormatTest {

    private static final EventTypeIdLookup TEST_LOOKUP = EventTypeIdLookup.from(
            Map.of(
                    AuditEventTypeCode.USER_AUTH_INITIATED.code(), 1,
                    AuditEventTypeCode.USER_AUTH_MFA_REQUIRED.code(), 4,
                    AuditEventTypeCode.USER_AUTH_FAILED.code(), 3,
                    AuditEventTypeCode.USER_AUTH_MFA_CODE_SENT.code(), 5,
                    AuditEventTypeCode.USER_TOKEN_REFRESH_SUCCESS.code(), 16,
                    AuditEventTypeCode.USER_TOKEN_REFRESH_FAILED.code(), 17),
            Map.of(
                    AuditEventTypeCode.USER_AUTH_INITIATED.code(),
                    "User login initiated for username {username}",
                    AuditEventTypeCode.USER_AUTH_MFA_REQUIRED.code(),
                    "User MFA required for username {username}",
                    AuditEventTypeCode.USER_AUTH_FAILED.code(),
                    "User login failed for username {username}, status {status}, error {error}",
                    AuditEventTypeCode.USER_AUTH_MFA_CODE_SENT.code(),
                    "User MFA verification code sent for username {username} via {mfa_method}, resend={resend}",
                    AuditEventTypeCode.USER_TOKEN_REFRESH_SUCCESS.code(),
                    "User token refresh succeeded for user {user}, client_identifier {client_identifier}",
                    AuditEventTypeCode.USER_TOKEN_REFRESH_FAILED.code(),
                    "User token refresh failed for client_identifier {client_identifier}, status {status}, error {error}"));

    @Test
    void renderAuthAuditMessage_initiated() {
        assertThat(UserAuthenticationAuditServiceImpl.renderAuthAuditMessage(
                        TEST_LOOKUP,
                        AuditEventTypeCode.USER_AUTH_INITIATED,
                        Map.of("username", "abc@ghgj.com")))
                .isEqualTo("User login initiated for username abc@ghgj.com");
    }

    @Test
    void renderAuthAuditMessage_mfaRequired() {
        assertThat(UserAuthenticationAuditServiceImpl.renderAuthAuditMessage(
                        TEST_LOOKUP,
                        AuditEventTypeCode.USER_AUTH_MFA_REQUIRED,
                        Map.of("username", "bob")))
                .isEqualTo("User MFA required for username bob");
    }

    @Test
    void placeholdersForOutcome_failure_invalidCredentials() {
        assertThat(UserAuthenticationAuditServiceImpl.renderAuthAuditMessage(
                        TEST_LOOKUP,
                        AuditEventTypeCode.USER_AUTH_FAILED,
                        UserAuthenticationAuditServiceImpl.placeholdersForOutcome(
                                "u@x.com", UserAuthenticationAuditService.OUTCOME_FAILURE_INVALID_CREDENTIALS)))
                .isEqualTo("User login failed for username u@x.com, status 401 Unauthorized, error INVALID_CREDENTIALS");
    }

    @Test
    void placeholdersForOutcome_failure_authServiceUnavailable() {
        assertThat(UserAuthenticationAuditServiceImpl.renderAuthAuditMessage(
                        TEST_LOOKUP,
                        AuditEventTypeCode.USER_AUTH_FAILED,
                        UserAuthenticationAuditServiceImpl.placeholdersForOutcome(
                                "anyone", UserAuthenticationAuditService.OUTCOME_FAILURE_AUTH_SERVICE_ERROR)))
                .isEqualTo(
                        "User login failed for username anyone, status 503 Service Unavailable, error AUTH_SERVICE_UNAVAILABLE");
    }

    @Test
    void placeholdersForOutcome_failure_mfaSessionExpired() {
        assertThat(UserAuthenticationAuditServiceImpl.renderAuthAuditMessage(
                        TEST_LOOKUP,
                        AuditEventTypeCode.USER_AUTH_FAILED,
                        UserAuthenticationAuditServiceImpl.placeholdersForOutcome(
                                "alice", UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_SESSION_EXPIRED)))
                .isEqualTo("User login failed for username alice, status 401 Unauthorized, error SESSION_EXPIRED");
    }

    @Test
    void placeholdersForOutcome_failure_mfaResendRateLimited() {
        assertThat(UserAuthenticationAuditServiceImpl.renderAuthAuditMessage(
                        TEST_LOOKUP,
                        AuditEventTypeCode.USER_AUTH_FAILED,
                        UserAuthenticationAuditServiceImpl.placeholdersForOutcome(
                                "alice", UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_RESEND_RATE_LIMITED)))
                .isEqualTo("User login failed for username alice, status 429 Too Many Requests, error TOO_MANY_REQUESTS");
    }

    @Test
    void placeholdersForOutcome_failure_noActiveChallenge() {
        assertThat(UserAuthenticationAuditServiceImpl.renderAuthAuditMessage(
                        TEST_LOOKUP,
                        AuditEventTypeCode.USER_AUTH_FAILED,
                        UserAuthenticationAuditServiceImpl.placeholdersForOutcome(
                                "alice", UserAuthenticationAuditService.OUTCOME_FAILURE_NO_ACTIVE_CHALLENGE)))
                .isEqualTo("User login failed for username alice, status 400 Bad Request, error NO_ACTIVE_CHALLENGE");
    }

    @Test
    void renderAuthAuditMessage_mfaCodeSent_includesResendFlag() {
        assertThat(UserAuthenticationAuditServiceImpl.renderAuthAuditMessage(
                        TEST_LOOKUP,
                        AuditEventTypeCode.USER_AUTH_MFA_CODE_SENT,
                        Map.of("username", "bob", "mfa_method", "sms", "resend", "false")))
                .isEqualTo("User MFA verification code sent for username bob via sms, resend=false");
        assertThat(UserAuthenticationAuditServiceImpl.renderAuthAuditMessage(
                        TEST_LOOKUP,
                        AuditEventTypeCode.USER_AUTH_MFA_CODE_SENT,
                        Map.of("username", "bob", "mfa_method", "email", "resend", "true")))
                .isEqualTo("User MFA verification code sent for username bob via email, resend=true");
    }

    @Test
    void renderAuthAuditMessage_refreshSuccess_includesClientIdentifier() {
        assertThat(UserAuthenticationAuditServiceImpl.renderAuthAuditMessage(
                        TEST_LOOKUP,
                        AuditEventTypeCode.USER_TOKEN_REFRESH_SUCCESS,
                        Map.of("user", "alice@example.com", "client_identifier", "'native_app'")))
                .isEqualTo(
                        "User token refresh succeeded for user alice@example.com, client_identifier 'native_app'");
    }

    @Test
    void renderAuthAuditMessage_refreshFailure_includesStatusAndError() {
        assertThat(UserAuthenticationAuditServiceImpl.renderAuthAuditMessage(
                        TEST_LOOKUP,
                        AuditEventTypeCode.USER_TOKEN_REFRESH_FAILED,
                        UserAuthenticationAuditServiceImpl.refreshFailurePlaceholders("native_app", "AUTH_SERVICE_UNAVAILABLE")))
                .isEqualTo(
                        "User token refresh failed for client_identifier 'native_app', status 503 Service Unavailable, error AUTH_SERVICE_UNAVAILABLE");
    }
}
