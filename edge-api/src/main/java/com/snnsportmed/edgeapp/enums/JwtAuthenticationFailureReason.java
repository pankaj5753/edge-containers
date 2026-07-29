package com.snnsportmed.edgeapp.enums;

/**
 * Codes returned as {@code error_code} when JWT bearer validation fails
 * ({@link com.snnsportmed.edgeapp.security.JWTAuthenticationFailureHandler}).
 */
public enum JwtAuthenticationFailureReason {

    AUTH_TOKEN_MISSING("AUTH_TOKEN_MISSING"),
    AUTHENTICATION_FAILED("AUTHENTICATION_FAILED"),
    AUTH_TOKEN_EXPIRED("AUTH_TOKEN_EXPIRED"),
    AUTH_TOKEN_ISSUER_MISMATCH("AUTH_TOKEN_ISSUER_MISMATCH"),
    AUTH_TOKEN_INVALID("AUTH_TOKEN_INVALID");

    private final String code;

    JwtAuthenticationFailureReason(String code) {
        this.code = code;
    }

    /** Stable wire/API value for JSON {@code error_code} and audit messages. */
    public String code() {
        return code;
    }

    /** {@code AUTHENTICATION_FAILED} only — logged at ERROR; other failures use WARN. */
    public boolean isSystemIssue() {
        return this == AUTHENTICATION_FAILED;
    }

    /** Expired token — logged at WARN. */
    public boolean isExpired() {
        return this == AUTH_TOKEN_EXPIRED;
    }
}
