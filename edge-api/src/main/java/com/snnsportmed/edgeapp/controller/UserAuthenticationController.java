package com.snnsportmed.edgeapp.controller;

import com.snnsportmed.edgeapp.dto.request.MfaChallengeRequest;
import com.snnsportmed.edgeapp.dto.request.MfaVerifyRequest;
import com.snnsportmed.edgeapp.dto.request.TokenRefreshRequest;
import com.snnsportmed.edgeapp.dto.request.UserLoginRequest;
import com.snnsportmed.edgeapp.dto.response.ApiErrorResponse;
import com.snnsportmed.edgeapp.dto.response.AuthErrorResponse;
import com.snnsportmed.edgeapp.dto.response.LoginMfaRequiredResponse;
import com.snnsportmed.edgeapp.dto.response.MfaChallengeErrorResponse;
import com.snnsportmed.edgeapp.dto.response.MfaChallengeSuccessResponse;
import com.snnsportmed.edgeapp.dto.response.MfaVerifyErrorResponse;
import com.snnsportmed.edgeapp.dto.response.MfaVerifySuccessResponse;
import com.snnsportmed.edgeapp.exception.UserCredentialsMissingException;
import com.snnsportmed.edgeapp.openapi.UserAuthenticationOpenApiExamples;
import com.snnsportmed.edgeapp.service.UserAuthenticationAuditService;
import com.snnsportmed.edgeapp.service.UserAuthenticationService;
import com.snnsportmed.edgeapp.service.UserAuthenticationSessionService;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;

import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Validated
@Tag(name = "Authentication", description = "User login, MFA challenge/verify, and token refresh")
public class UserAuthenticationController {

    private final UserAuthenticationService userAuthenticationService;
    private final UserAuthenticationAuditService userAuthenticationAuditService;
    private final UserAuthenticationSessionService userAuthenticationSessionService;

    @Operation(
            summary = "Login",
            description = "Authenticates username and password with Okta IDX. When MFA is required, returns a session id and enrolled MFA options.")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "MFA required",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = LoginMfaRequiredResponse.class),
                            examples = @ExampleObject(value = UserAuthenticationOpenApiExamples.LOGIN_200))),
            @ApiResponse(
                    responseCode = "400",
                    description = "Missing username/password (INVALID_REQUEST) or malformed JSON (BAD_REQUEST_BODY)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(oneOf = {AuthErrorResponse.class, ApiErrorResponse.class}),
                            examples = {
                                    @ExampleObject(
                                            name = "INVALID_REQUEST",
                                            value = UserAuthenticationOpenApiExamples.INVALID_REQUEST),
                                    @ExampleObject(
                                            name = "BAD_REQUEST_BODY",
                                            value = UserAuthenticationOpenApiExamples.BAD_REQUEST_BODY)
                            })),
            @ApiResponse(
                    responseCode = "401",
                    description = "Invalid credentials (INVALID_CREDENTIALS)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = AuthErrorResponse.class),
                            examples = @ExampleObject(value = UserAuthenticationOpenApiExamples.INVALID_CREDENTIALS))),
            @ApiResponse(
                    responseCode = "503",
                    description = "Authentication service unavailable (AUTH_SERVICE_UNAVAILABLE)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = AuthErrorResponse.class),
                            examples = @ExampleObject(value = UserAuthenticationOpenApiExamples.AUTH_SERVICE_UNAVAILABLE)))
    })
    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> login(@RequestBody UserLoginRequest body, HttpServletRequest httpRequest) {
        String clientIp = ClientIpResolver.resolve(httpRequest);
        if (!hasUsernameAndPassword(body)) {
            String user = body != null && StringUtils.hasText(body.getUsername()) ? body.getUsername() : "";
            userAuthenticationAuditService.record(user, clientIp, UserCredentialsMissingException.AUDIT_OUTCOME);
            return ResponseEntity.badRequest().body(UserCredentialsMissingException.structuredResponse());
        }
        return userAuthenticationService.login(body, clientIp);
    }

    @Operation(
            summary = "MFA challenge or resend",
            description = """
                    Sends or resends an MFA verification code for SMS or email on the hospital LAN.

                    **First challenge** (`resend` absent or false): Edge calls Okta `/idp/idx/challenge` with the \
                    selected authenticator and updates the session stateHandle.

                    **Resend** (`resend: true`): Edge calls Okta `/idp/idx/challenge/resend` on the **active** factor \
                    only, invalidating the previous code. The tablet may call resend repeatedly while the session is \
                    valid (idempotent), subject to Okta rate limits.

                    **Switch factor**: send `resend: false` (or omit) with a different `mfa_method` — do not use \
                    resend to change factor.""")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "MFA code sent (mfa_sent) or resent (mfa_resent). Session stateHandle is updated after each successful Okta call.",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = MfaChallengeSuccessResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "mfa_sent",
                                            summary = "First-time challenge",
                                            value = UserAuthenticationOpenApiExamples.MFA_CHALLENGE_200),
                                    @ExampleObject(
                                            name = "mfa_resent",
                                            summary = "Resend (resend=true)",
                                            value = UserAuthenticationOpenApiExamples.MFA_CHALLENGE_200_RESEND)
                            })),
            @ApiResponse(
                    responseCode = "400",
                    description = """
                            INVALID_REQUEST (missing session_id/mfa_method), INVALID_MFA_METHOD, \
                            NO_ACTIVE_CHALLENGE (resend without prior challenge or resend for a non-active factor — \
                            send without resend to switch factor), or BAD_REQUEST_BODY""",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(oneOf = {MfaChallengeErrorResponse.class, AuthErrorResponse.class, ApiErrorResponse.class}),
                            examples = {
                                    @ExampleObject(
                                            name = "INVALID_REQUEST",
                                            value = UserAuthenticationOpenApiExamples.MFA_CHALLENGE_INVALID_REQUEST),
                                    @ExampleObject(
                                            name = "NO_ACTIVE_CHALLENGE",
                                            value = UserAuthenticationOpenApiExamples.NO_ACTIVE_CHALLENGE),
                                    @ExampleObject(
                                            name = "BAD_REQUEST_BODY",
                                            value = UserAuthenticationOpenApiExamples.BAD_REQUEST_BODY)
                            })),
            @ApiResponse(
                    responseCode = "401",
                    description = "Session expired or invalid (SESSION_EXPIRED). Tablet should return to login.",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = AuthErrorResponse.class),
                            examples = @ExampleObject(value = UserAuthenticationOpenApiExamples.SESSION_EXPIRED))),
            @ApiResponse(
                    responseCode = "422",
                    description = "MFA delivery failed on initial send (MFA_DELIVERY_FAILED). Returns alternate mfa_options.",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = MfaChallengeErrorResponse.class),
                            examples = @ExampleObject(value = UserAuthenticationOpenApiExamples.MFA_DELIVERY_FAILED))),
            @ApiResponse(
                    responseCode = "429",
                    description = """
                            Resend rate limited (TOO_MANY_REQUESTS). Okta cooldown: email ~5s (errors.E0000118), \
                            SMS ~30s (errors.E0000109). Message text is forwarded from Okta. Returns all mfa_options; \
                            retry after the wait period.""",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = MfaChallengeErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "email_cooldown",
                                            summary = "Email resend too soon",
                                            value = UserAuthenticationOpenApiExamples.TOO_MANY_REQUESTS_EMAIL),
                                    @ExampleObject(
                                            name = "sms_cooldown",
                                            summary = "SMS resend too soon",
                                            value = UserAuthenticationOpenApiExamples.TOO_MANY_REQUESTS_SMS)
                            })),
            @ApiResponse(
                    responseCode = "503",
                    description = "Authentication service unavailable (AUTH_SERVICE_UNAVAILABLE)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = AuthErrorResponse.class),
                            examples = @ExampleObject(value = UserAuthenticationOpenApiExamples.AUTH_SERVICE_UNAVAILABLE)))
    })
    @PostMapping(value = "/mfa/challenge", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> mfaChallenge(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "First challenge omits resend or sets resend=false; resend=true replays the active factor only.",
                    required = true,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = MfaChallengeRequest.class),
                            examples = {
                                    @ExampleObject(
                                            name = "first_challenge",
                                            summary = "First-time challenge",
                                            value = UserAuthenticationOpenApiExamples.MFA_CHALLENGE_REQUEST_FIRST),
                                    @ExampleObject(
                                            name = "resend",
                                            summary = "Resend code",
                                            value = UserAuthenticationOpenApiExamples.MFA_CHALLENGE_REQUEST_RESEND)
                            }))
            @RequestBody
            MfaChallengeRequest body,
            HttpServletRequest httpRequest) {
        String clientIp = ClientIpResolver.resolve(httpRequest);
        if (!hasSessionIdAndMfaMethod(body)) {
            String user = auditUsernameForMfaChallenge(body);
            userAuthenticationAuditService.record(user, clientIp, UserCredentialsMissingException.AUDIT_OUTCOME);
            return ResponseEntity.badRequest()
                    .body(UserCredentialsMissingException.structuredResponseMfaChallengeInvalidRequest());
        }
        return userAuthenticationService.challenge(body, clientIp);
    }

    @Operation(
            summary = "MFA verify",
            description = "Submits the MFA verification code and, on success, returns Cognito session tokens.")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Authentication successful",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = MfaVerifySuccessResponse.class),
                            examples = @ExampleObject(value = UserAuthenticationOpenApiExamples.AUTH_TOKEN))),
            @ApiResponse(
                    responseCode = "400",
                    description = "Missing session_id or mfa_code (INVALID_REQUEST) or malformed JSON (BAD_REQUEST_BODY)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(oneOf = {AuthErrorResponse.class, ApiErrorResponse.class}),
                            examples = {
                                    @ExampleObject(
                                            name = "INVALID_REQUEST",
                                            value = UserAuthenticationOpenApiExamples.INVALID_REQUEST),
                                    @ExampleObject(
                                            name = "BAD_REQUEST_BODY",
                                            value = UserAuthenticationOpenApiExamples.BAD_REQUEST_BODY)
                            })),
            @ApiResponse(
                    responseCode = "401",
                    description = "Incorrect code (INVALID_MFA_CODE) or session expired (SESSION_EXPIRED)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = MfaVerifyErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "INVALID_MFA_CODE",
                                            value = UserAuthenticationOpenApiExamples.INVALID_MFA_CODE),
                                    @ExampleObject(
                                            name = "SESSION_EXPIRED",
                                            value = UserAuthenticationOpenApiExamples.SESSION_EXPIRED)
                            })),
            @ApiResponse(
                    responseCode = "423",
                    description = "Too many failed MFA attempts (MFA_LOCKED)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = AuthErrorResponse.class),
                            examples = @ExampleObject(value = UserAuthenticationOpenApiExamples.MFA_LOCKED))),
            @ApiResponse(
                    responseCode = "503",
                    description = "Authentication service unavailable (AUTH_SERVICE_UNAVAILABLE)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = AuthErrorResponse.class),
                            examples = @ExampleObject(value = UserAuthenticationOpenApiExamples.AUTH_SERVICE_UNAVAILABLE)))
    })
    @PostMapping(value = "/mfa/verify", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> mfaVerify(@RequestBody MfaVerifyRequest body, HttpServletRequest httpRequest) {
        String clientIp = ClientIpResolver.resolve(httpRequest);
        if (!hasSessionIdAndMfaCode(body)) {
            String user = auditUsernameForMfaVerify(body);
            userAuthenticationAuditService.record(user, clientIp, UserCredentialsMissingException.AUDIT_OUTCOME);
            return ResponseEntity.badRequest()
                    .body(UserCredentialsMissingException.structuredResponseMfaVerifyInvalidRequest());
        }
        return userAuthenticationService.verify(body, clientIp);
    }

    @Operation(
            summary = "Refresh tokens",
            description = "Exchanges a Cognito refresh token for a new session when client_identifier matches the Edge deployment.")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Tokens refreshed",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = MfaVerifySuccessResponse.class),
                            examples = @ExampleObject(value = UserAuthenticationOpenApiExamples.AUTH_TOKEN))),
            @ApiResponse(
                    responseCode = "400",
                    description = "Missing refresh_token (MISSING_REFRESH_TOKEN), missing client_identifier (MISSING_CLIENT_IDENTIFIER), unknown client (INVALID_CLIENT), or malformed JSON (BAD_REQUEST_BODY)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(oneOf = {AuthErrorResponse.class, ApiErrorResponse.class}),
                            examples = {
                                    @ExampleObject(
                                            name = "MISSING_REFRESH_TOKEN",
                                            value = UserAuthenticationOpenApiExamples.MISSING_REFRESH_TOKEN),
                                    @ExampleObject(
                                            name = "BAD_REQUEST_BODY",
                                            value = UserAuthenticationOpenApiExamples.BAD_REQUEST_BODY)
                            })),
            @ApiResponse(
                    responseCode = "401",
                    description = "Refresh token invalid or expired (TOKEN_EXPIRED)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = AuthErrorResponse.class),
                            examples = @ExampleObject(value = UserAuthenticationOpenApiExamples.TOKEN_EXPIRED))),
            @ApiResponse(
                    responseCode = "503",
                    description = "Authentication service unavailable (AUTH_SERVICE_UNAVAILABLE)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = AuthErrorResponse.class),
                            examples = @ExampleObject(value = UserAuthenticationOpenApiExamples.AUTH_SERVICE_UNAVAILABLE)))
    })
    @PostMapping(value = "/refresh", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> refresh(
            @RequestBody(required = false) TokenRefreshRequest body,
            HttpServletRequest httpRequest) {
        String clientIp = ClientIpResolver.resolve(httpRequest);
        return userAuthenticationService.refresh(body, clientIp);
    }

    private String auditUsernameForMfaVerify(MfaVerifyRequest body) {
        if (body == null || !StringUtils.hasText(body.getSessionId())) {
            return "";
        }
        return userAuthenticationSessionService.get(body.getSessionId())
                .map(state -> state.username() == null ? "" : state.username())
                .orElse("");
    }

    private String auditUsernameForMfaChallenge(MfaChallengeRequest body) {
        if (body == null || !StringUtils.hasText(body.getSessionId())) {
            return "";
        }
        return userAuthenticationSessionService.get(body.getSessionId())
                .map(state -> state.username() == null ? "" : state.username())
                .orElse("");
    }

    private static boolean hasUsernameAndPassword(UserLoginRequest body) {
        if (body == null) {
            return false;
        }
        return StringUtils.hasText(body.getUsername()) && StringUtils.hasText(body.getPassword());
    }

    private static boolean hasSessionIdAndMfaMethod(MfaChallengeRequest body) {
        if (body == null) {
            return false;
        }
        return StringUtils.hasText(body.getSessionId()) && StringUtils.hasText(body.getMfaMethod());
    }

    private static boolean hasSessionIdAndMfaCode(MfaVerifyRequest body) {
        if (body == null) {
            return false;
        }
        return StringUtils.hasText(body.getSessionId()) && StringUtils.hasText(body.getMfaCode());
    }
}
