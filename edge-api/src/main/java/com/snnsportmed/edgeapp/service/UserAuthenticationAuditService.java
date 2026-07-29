package com.snnsportmed.edgeapp.service;

public interface UserAuthenticationAuditService {

    String OUTCOME_AUTH_INITIATED = "USER_AUTH_INITIATED";

    String OUTCOME_MFA_REQUIRED = "USER_AUTH_MFA_REQUIRED";

    String OUTCOME_AUTH_SUCCESS = "USER_AUTH_SUCCESS";

    String OUTCOME_FAILURE_INVALID_CREDENTIALS = "FAILURE_INVALID_CREDENTIALS";

    String OUTCOME_FAILURE_AUTH_SERVICE_ERROR = "FAILURE_AUTH_SERVICE_ERROR";

    String OUTCOME_FAILURE_MISSING_CREDENTIALS = "FAILURE_INVALID_REQUEST";

    String OUTCOME_FAILURE_MFA_SESSION_EXPIRED = "FAILURE_MFA_SESSION_EXPIRED";

    String OUTCOME_FAILURE_MFA_INVALID_METHOD = "FAILURE_MFA_INVALID_METHOD";

    String OUTCOME_FAILURE_NO_ACTIVE_CHALLENGE = "FAILURE_NO_ACTIVE_CHALLENGE";

    String OUTCOME_FAILURE_MFA_DELIVERY = "FAILURE_MFA_DELIVERY";

    String OUTCOME_FAILURE_MFA_RESEND_RATE_LIMITED = "FAILURE_MFA_RESEND_RATE_LIMITED";

    String OUTCOME_FAILURE_MFA_LOCKED = "FAILURE_MFA_LOCKED";

    String OUTCOME_FAILURE_INVALID_MFA_CODE = "FAILURE_INVALID_MFA_CODE";

    void record(String username, String clientIp, String outcome);

    void recordMfaCodeSent(String username, String clientIp, String mfaMethod, boolean resend);

    /** Logs and persists successful end-to-end authentication (MFA verified, Cognito tokens issued). */
    void recordAuthenticationSuccess(String username, String clientIp);

    /**
     * Security audit for Cognito token refresh ({@code POST /api/auth/refresh}).
     */
    void recordTokenRefresh(
            String actorUsername,
            String auditUser,
            String clientIdentifier,
            String clientIp,
            boolean success,
            String errorCodeOrNull);
}
