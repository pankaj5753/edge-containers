package com.snnsportmed.edgeapp.exception;

import com.snnsportmed.edgeapp.dto.response.StructuredAuthErrorResponse;
import com.snnsportmed.edgeapp.service.UserAuthenticationAuditService;
import org.springframework.http.HttpStatus;

public class UserCredentialsMissingException extends BaseException {

    public static final String ERROR_CODE = "INVALID_REQUEST";
    public static final String DEFAULT_MESSAGE = "Missing required fields: username, password";
    public static final String MFA_CHALLENGE_DEFAULT_MESSAGE =
            "Missing required fields: session_id, mfa_method";

    public static final String MFA_CHALLENGE_INVALID_RESEND_MESSAGE =
            "Invalid resend value; must be true or false.";

    public static final String MFA_VERIFY_DEFAULT_MESSAGE =
            "Missing required fields: session_id, mfa_code";

    public static final String AUDIT_OUTCOME = UserAuthenticationAuditService.OUTCOME_FAILURE_MISSING_CREDENTIALS;

    public UserCredentialsMissingException() {
        super(DEFAULT_MESSAGE, HttpStatus.BAD_REQUEST, ERROR_CODE, true, false);
    }

    public static StructuredAuthErrorResponse structuredResponse() {
        return StructuredAuthErrorResponse.builder()
                .status("400")
                .errorCode(ERROR_CODE)
                .message(DEFAULT_MESSAGE)
                .retry(false)
                .build();
    }

    public static StructuredAuthErrorResponse structuredResponseMfaChallengeInvalidRequest() {
        return StructuredAuthErrorResponse.builder()
                .status("400")
                .errorCode(ERROR_CODE)
                .message(MFA_CHALLENGE_DEFAULT_MESSAGE)
                .retry(false)
                .build();
    }

    public static StructuredAuthErrorResponse structuredResponseMfaChallengeInvalidResend() {
        return StructuredAuthErrorResponse.builder()
                .status("400")
                .errorCode(ERROR_CODE)
                .message(MFA_CHALLENGE_INVALID_RESEND_MESSAGE)
                .retry(false)
                .build();
    }

    public static StructuredAuthErrorResponse structuredResponseMfaVerifyInvalidRequest() {
        return StructuredAuthErrorResponse.builder()
                .status("400")
                .errorCode(ERROR_CODE)
                .message(MFA_VERIFY_DEFAULT_MESSAGE)
                .retry(false)
                .build();
    }
}
