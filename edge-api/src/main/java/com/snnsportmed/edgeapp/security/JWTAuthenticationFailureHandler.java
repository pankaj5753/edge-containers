package com.snnsportmed.edgeapp.security;

import com.snnsportmed.edgeapp.constants.JwtAuthenticationConstants;
import com.snnsportmed.edgeapp.enums.JwtAuthenticationFailureReason;
import com.snnsportmed.edgeapp.service.JwtAuthenticationAuditService;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.Locale;

@Component
public class JWTAuthenticationFailureHandler implements AuthenticationEntryPoint {

    private static final Logger log =

            LoggerFactory.getLogger(JWTAuthenticationFailureHandler.class);

    private final JwtAuthenticationAuditService jwtAuthenticationAuditService;

    public JWTAuthenticationFailureHandler(JwtAuthenticationAuditService jwtAuthenticationAuditService) {
        this.jwtAuthenticationAuditService = jwtAuthenticationAuditService;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException ex
    ) throws IOException {

        JwtAuthenticationFailureReason reason = classify(ex);
        String reasonCode = reason.code();
        String userName = JwtUsernameExtractor.fromAuthorizationHeader(request);

        logValidationFailure(request, reason);

        jwtAuthenticationAuditService.logBearerValidationFailed(request, reasonCode, userName);

        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        response.getWriter()
                .write(
                        JwtAuthenticationConstants.JsonErrorResponse.UNAUTHORIZED_BODY_TEMPLATE.formatted(reasonCode));
    }

    private JwtAuthenticationFailureReason classify(AuthenticationException ex) {

        BadJwtException badJwt = findBadJwtException(ex);
        if (badJwt != null) {
            return classifyBadJwtException(badJwt);
        }

        if (ex instanceof InsufficientAuthenticationException) {
            return JwtAuthenticationFailureReason.AUTH_TOKEN_MISSING;
        }

        return JwtAuthenticationFailureReason.AUTHENTICATION_FAILED;
    }

    /**
     * Decode-time failures (including expired {@code exp}) surface as {@link BadJwtException},
     * wrapped by {@link org.springframework.security.oauth2.server.resource.InvalidBearerTokenException}
     * in {@link org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider}.
     * Those are not {@link JwtValidationException} (that type is for post-decode validators only).
     */
    private BadJwtException findBadJwtException(Throwable ex) {
        Throwable t = ex;
        while (t != null) {
            if (t instanceof BadJwtException bje) {
                return bje;
            }
            t = t.getCause();
        }
        return null;
    }
    
    private JwtAuthenticationFailureReason classifyBadJwtException(BadJwtException badJwt) {

        Throwable t = badJwt;
        while (t != null) {
            String msg = t.getMessage();
            if (msg != null
                    && msg.toLowerCase(Locale.ROOT)
                            .contains(JwtAuthenticationConstants.BadJwtMessageMatchers.EXPIRED)) {
                return JwtAuthenticationFailureReason.AUTH_TOKEN_EXPIRED;
            } else if (msg != null
                    && (msg.toLowerCase(Locale.ROOT)
                                    .contains(JwtAuthenticationConstants.BadJwtMessageMatchers.ISS_CLAIM)
                            || msg.toLowerCase(Locale.ROOT)
                                    .contains(JwtAuthenticationConstants.BadJwtMessageMatchers.ISSUER))) {
                return JwtAuthenticationFailureReason.AUTH_TOKEN_ISSUER_MISMATCH;
            }
            t = t.getCause();
        }

        return JwtAuthenticationFailureReason.AUTH_TOKEN_INVALID;
    }

    private void logValidationFailure(HttpServletRequest request, JwtAuthenticationFailureReason reason) {
        String sourceIp = ClientIpResolver.resolve(request);
        String requestPath = request.getRequestURI();
        Instant timestamp = Instant.now();
        if (reason.isExpired()) {
            log.warn(
                    JwtAuthenticationConstants.JwtLogFormat.TOKEN_VALIDATION_FAILED,
                    sourceIp,
                    requestPath,
                    reason.code(),
                    timestamp);
            return;
        }
        if (reason.isSystemIssue()) {
            log.error(
                    JwtAuthenticationConstants.JwtLogFormat.TOKEN_VALIDATION_FAILED,
                    sourceIp,
                    requestPath,
                    reason.code(),
                    timestamp);
            return;
        }
        log.warn(
                JwtAuthenticationConstants.JwtLogFormat.TOKEN_VALIDATION_FAILED,
                sourceIp,
                requestPath,
                reason.code(),
                timestamp);
    }

}