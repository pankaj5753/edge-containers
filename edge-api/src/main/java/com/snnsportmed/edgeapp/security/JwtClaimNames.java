package com.snnsportmed.edgeapp.security;

/**
 * Standard JWT claim names used across APIs. Values are read through {@link JwtAuthenticationSupport#getClaimString(String)}
 * (trim only).
 */
public final class JwtClaimNames {

    /** Username / principal label from IdP (e.g. Okta custom username). */
    public static final String USERNAME = "username";

    private JwtClaimNames() {}
}
