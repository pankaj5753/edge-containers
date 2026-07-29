package com.snnsportmed.edgeapp.openapi;

/**
 * Example JSON payloads for User Authentication OpenAPI documentation.
 */
public final class UserAuthenticationOpenApiExamples {

    private UserAuthenticationOpenApiExamples() {}

    public static final String LOGIN_200 = """
            {
              "status": "mfa_required",
              "session_id": "edge-sess-abc123",
              "mfa_options": [
                { "type": "email", "label": "Email", "hint": "d***h@hospital.org" },
                { "type": "sms", "label": "Phone (SMS)", "hint": "+1 XXX-XXX-1234" }
              ]
            }""";

    public static final String INVALID_REQUEST = """
            {
              "status": "400",
              "error_code": "INVALID_REQUEST",
              "message": "Missing required fields: username, password",
              "retry": false
            }""";

    public static final String INVALID_CREDENTIALS = """
            {
              "status": "error",
              "error_code": "INVALID_CREDENTIALS",
              "message": "Username or password is incorrect.",
              "retry": true
            }""";

    public static final String AUTH_SERVICE_UNAVAILABLE = """
            {
              "status": "error",
              "error_code": "AUTH_SERVICE_UNAVAILABLE",
              "message": "Authentication service is temporarily unavailable.",
              "retry": true
            }""";

    public static final String BAD_REQUEST_BODY = """
            {
              "status": 400,
              "error_code": "BAD_REQUEST_BODY",
              "message": "Request body could not be parsed"
            }""";

    public static final String MFA_CHALLENGE_REQUEST_FIRST = """
            {
              "session_id": "edge-sess-a1b2c3d4e5",
              "mfa_method": "sms"
            }""";

    public static final String MFA_CHALLENGE_REQUEST_RESEND = """
            {
              "session_id": "edge-sess-a1b2c3d4e5",
              "mfa_method": "sms",
              "resend": true
            }""";

    public static final String MFA_CHALLENGE_200 = """
            {
              "status": "mfa_sent",
              "session_id": "edge-sess-a1b2c3d4e5",
              "mfa_method": "sms",
              "message": "Verification code sent to +1 XXX-XXX-1234."
            }""";

    public static final String MFA_CHALLENGE_200_RESEND = """
            {
              "status": "mfa_resent",
              "session_id": "edge-sess-a1b2c3d4e5",
              "mfa_method": "sms",
              "message": "New verification code sent to +1 XXX-XXX-1234."
            }""";

    public static final String MFA_CHALLENGE_INVALID_REQUEST = """
            {
              "status": "400",
              "error_code": "INVALID_REQUEST",
              "message": "Missing required fields: session_id, mfa_method",
              "retry": false
            }""";

    public static final String SESSION_EXPIRED = """
            {
              "status": "error",
              "error_code": "SESSION_EXPIRED",
              "message": "Your login session has expired. Please sign in again.",
              "retry": false
            }""";

    public static final String NO_ACTIVE_CHALLENGE = """
            {
              "status": "error",
              "error_code": "NO_ACTIVE_CHALLENGE",
              "message": "No MFA challenge has been initiated for this method. Send without resend flag first.",
              "retry": false
            }""";

    public static final String MFA_DELIVERY_FAILED = """
            {
              "status": "error",
              "error_code": "MFA_DELIVERY_FAILED",
              "message": "Could not send verification code. Try a different method.",
              "retry": true,
              "mfa_options": [
                { "type": "email", "label": "Email", "hint": "d***h@hospital.org" }
              ]
            }""";

    public static final String TOO_MANY_REQUESTS_EMAIL = """
            {
              "status": "error",
              "error_code": "TOO_MANY_REQUESTS",
              "message": "An email was recently sent. Please wait 5 seconds before trying again.",
              "retry": true,
              "mfa_options": [
                { "type": "email", "label": "Email", "hint": "d***h@hospital.org" },
                { "type": "sms", "label": "Phone (SMS)", "hint": "+1 XXX-XXX-1234" }
              ]
            }""";

    public static final String TOO_MANY_REQUESTS_SMS = """
            {
              "status": "error",
              "error_code": "TOO_MANY_REQUESTS",
              "message": "An SMS message was recently sent. Please wait 30 seconds before trying again.",
              "retry": true,
              "mfa_options": [
                { "type": "email", "label": "Email", "hint": "d***h@hospital.org" },
                { "type": "sms", "label": "Phone (SMS)", "hint": "+1 XXX-XXX-1234" }
              ]
            }""";

    public static final String AUTH_TOKEN = """
            {
              "status": "success",
              "access_token": "eyJ...",
              "id_token": "eyJ...",
              "token_type": "Bearer",
              "expires_in": 3600,
              "refresh_token": "eyJ..."
            }""";

    public static final String INVALID_MFA_CODE = """
            {
              "status": "error",
              "error_code": "INVALID_MFA_CODE",
              "message": "Incorrect verification code.",
              "retry": true,
              "attempts_remaining": 2
            }""";

    public static final String MFA_LOCKED = """
            {
              "status": "error",
              "error_code": "MFA_LOCKED",
              "message": "Too many failed attempts. Please sign in again.",
              "retry": false
            }""";

    public static final String MISSING_REFRESH_TOKEN = """
            {
              "status": "error",
              "error_code": "MISSING_REFRESH_TOKEN",
              "message": "'refresh_token' is required",
              "retry": false
            }""";

    public static final String TOKEN_EXPIRED = """
            {
              "status": "error",
              "error_code": "TOKEN_EXPIRED",
              "message": "Refresh token is invalid or expired. Please login again.",
              "retry": false
            }""";
}
