package com.snnsportmed.edgeapp.exception;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.controller.UserAuthenticationController;
import com.snnsportmed.edgeapp.dto.response.ApiErrorResponse;
import com.snnsportmed.edgeapp.service.UserAuthenticationAuditService;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = UserAuthenticationController.class)
public class UserAuthenticationExceptionHandler {

    private final UserAuthenticationAuditService userAuthenticationAuditService;

    public UserAuthenticationExceptionHandler(
            @Autowired(required = false) UserAuthenticationAuditService userAuthenticationAuditService) {
        this.userAuthenticationAuditService = userAuthenticationAuditService;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<?> handleUnreadableAuthBody(
            HttpMessageNotReadableException ex, HttpServletRequest request) {

        if (HttpMessageNotReadableSupport.isJacksonLongNumericOverflow(ex)) {
            log.warn("JSON numeric out of range for long: {}", ex.getMessage());
            ApiErrorResponse body =
                    ApiErrorResponse.builder()
                            .status(HttpStatus.BAD_REQUEST.value())
                            .errorcode("FILE_SIZE_BYTES_NUMERIC_RANGE")
                            .message(FileUploadConstants.MSG_FILE_SIZE_BYTES_NUMERIC_RANGE)
                            .build();
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
        }

        String uri = request.getRequestURI();
        boolean mfaChallenge = uri != null && uri.contains("/mfa/challenge");
        boolean mfaVerify = uri != null && uri.contains("/mfa/verify");
        boolean invalidResend = mfaChallenge && HttpMessageNotReadableSupport.isInvalidMfaChallengeResendField(ex);

        if (invalidResend) {
            log.warn("Invalid resend value in MFA challenge request: {}", ex.getMessage());
        } else {
            log.warn("Malformed or unreadable auth request body: {}", ex.getMessage());
        }

        String clientIp = ClientIpResolver.resolve(request);
        if (userAuthenticationAuditService != null) {
            userAuthenticationAuditService.record("", clientIp, UserCredentialsMissingException.AUDIT_OUTCOME);
        }

        if (invalidResend) {
            return ResponseEntity.badRequest()
                    .body(UserCredentialsMissingException.structuredResponseMfaChallengeInvalidResend());
        }

        return ResponseEntity.badRequest()
                .body(
                        mfaChallenge
                                ? UserCredentialsMissingException.structuredResponseMfaChallengeInvalidRequest()
                                : mfaVerify
                                        ? UserCredentialsMissingException.structuredResponseMfaVerifyInvalidRequest()
                                        : UserCredentialsMissingException.structuredResponse());
    }
}
