package com.snnsportmed.edgeapp.constants;

import java.util.List;
import java.util.Set;

/**
 * Centralized constants (string literals) for JWT security, logging, API errors, and audit messages.
 */
public final class JwtAuthenticationConstants {

    /**
     * does not persist skipped-path audit records.
     */
    public static final Set<String> PERMIT_ALL_HEALTH_PATHS_SKIP_AUDIT =
            Set.of("/api/health", "/actuator/health");

    /** Ant patterns aligned with {@link com.snnsportmed.edgeapp.config.SecurityConfig} permitAll rules. */
    public static final List<String> PERMIT_ALL_PATH_PATTERNS = List.of(
            "/api/auth/login",
            "/api/auth/mfa/**",
            "/api/auth/refresh",
            "/api/health",
            "/actuator/health",
            "/actuator/info",
            "/api/procedures",
            "/api/procedures/**",
            "/api/worklist/recon",
            "/api/dicom/store",
            "/api/dicom/store-status",
            "/v3/api-docs",
            "/v3/api-docs/**",
            "/swagger-ui.html",
            "/swagger-ui/**"
    );

    /**
     * Substrings matched (case-insensitive) against {@link org.springframework.security.oauth2.jwt.BadJwtException}
     * causes when classifying {@link com.snnsportmed.edgeapp.security.JWTAuthenticationFailureHandler} failure codes.
     */
    public static final class BadJwtMessageMatchers {
        public static final String EXPIRED = "expired";
        public static final String ISS_CLAIM = "iss claim";
        public static final String ISSUER = "issuer";

        private BadJwtMessageMatchers() {}
    }

    public static final class JwtLogFormat {
        public static final String TOKEN_VALIDATION_FAILED =
                "JWT Bearer token validation failed for sourceIp {}, requestPath {}, failureReason {}, timestamp {}";
        public static final String TOKEN_VALIDATION_SUCCESS =
                "JWT Bearer token validation succeeded for sourceIp {}, requestPath {}, timestamp {}";
        public static final String SKIP_JWT_FOR_PERMITTED_PATH =
                "JWT token validation skipped for permitted path for sourceIp {} requestPath {} timestamp {}";
        /** Used when request IP or URI is unknown for optional debug logging. */
        public static final String MISSING_IP_OR_PATH_PLACEHOLDER = "n/a";

        private JwtLogFormat() {}
    }

    public static final class JsonErrorResponse {
        /**
         * Single {@link String#formatted(Object)} argument: {@link com.snnsportmed.edgeapp.enums.JwtAuthenticationFailureReason#code()}.
         */
        public static final String UNAUTHORIZED_BODY_TEMPLATE = """
                {
                  "error": "unauthorized",
                  "error_code": "%s"
                }
                """;

        private JsonErrorResponse() {}
    }

    public static final class JwtAuditPersistWarn {
        public static final String BEARER_FAILURE = "Failed to persist JWT bearer token failure audit reason=\"{}\"";
        public static final String BEARER_SUCCESS = "Failed to persist JWT bearer token success audit username=\"{}\"";
        public static final String SKIPPED_PATH = "Failed to persist JWT skipped-path audit path=\"{}\"";

        private JwtAuditPersistWarn() {}
    }

    /**
     * Keys for {@code event_type.message_template} placeholders passed to audit rendering (must match DB tokens,
     * e.g. {@code {sourceip}} in {@code message_template}).
     */
    public static final class JwtAuditMessagePlaceholder {
        public static final String REQUEST_PATH = "requestpath";
        public static final String FAILURE_REASON = "failurereason";
        public static final String HTTP_STATUS = "httpstatus";
        public static final String SUBJECT = "subject";

        private JwtAuditMessagePlaceholder() {}
    }

    public static final class JwtAuditConfiguration {
        public static final String EVENT_TYPE_NOT_CONFIGURED_MESSAGE_PREFIX =
                "Audit event type not configured in event_type: ";
        public static final String AUDIT_EVENT_TYPE_NOT_CONFIGURED_CODE = "AUDIT_EVENT_TYPE_NOT_CONFIGURED";

        private JwtAuditConfiguration() {}
    }

    public static final class JwtClaimName {
        public static final String PREFERRED_USERNAME = "preferred_username";
        public static final String EMAIL = "email";
        public static final String USERNAME = "username";

        private JwtClaimName() {}
    }

    private JwtAuthenticationConstants() {}
}
