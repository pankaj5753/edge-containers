package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.dto.request.MfaChallengeRequest;
import com.snnsportmed.edgeapp.dto.request.TokenRefreshRequest;
import com.snnsportmed.edgeapp.dto.request.UserLoginRequest;
import com.snnsportmed.edgeapp.dto.response.MfaChallengeSuccessResponse;
import com.snnsportmed.edgeapp.dto.response.MfaOptionResponse;
import com.snnsportmed.edgeapp.dto.response.MfaVerifySuccessResponse;
import com.snnsportmed.edgeapp.exception.AuthServiceUnavailableException;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.exception.InvalidCredentialsException;
import com.snnsportmed.edgeapp.exception.InvalidMfaMethodException;
import com.snnsportmed.edgeapp.exception.MfaDeliveryFailedException;
import com.snnsportmed.edgeapp.exception.MfaResendRateLimitedException;
import com.snnsportmed.edgeapp.exception.NoActiveChallengeException;
import com.snnsportmed.edgeapp.exception.SessionExpiredException;
import com.snnsportmed.edgeapp.okta.IdxChallengeResult;
import com.snnsportmed.edgeapp.okta.IdxLoginResult;
import com.snnsportmed.edgeapp.okta.MfaOptionBinding;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.okta.OktaIdxClient;
import com.snnsportmed.edgeapp.service.ClpAuthExchangeClient;
import com.snnsportmed.edgeapp.service.UserAuthenticationAuditService;
import com.snnsportmed.edgeapp.service.UserAuthenticationSessionService;
import com.snnsportmed.edgeapp.service.UserAuthenticationSessionState;
import org.mockito.InOrder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("User authentication service")
class UserAuthenticationServiceImplTest {

    private static final String CLIENT_IP_CHALLENGE = "10.25.25.25";

    @Mock
    private OktaIdxClient oktaIdxClient;

    @Mock
    private UserAuthenticationSessionService userAuthenticationSessionService;

    @Mock
    private UserAuthenticationAuditService userAuthenticationAuditService;

    @Mock
    private ClpAuthExchangeClient clpAuthExchangeClient;

    private UserAuthenticationServiceImpl userAuthenticationService;

    private final EdgeProperties edgeProperties = new EdgeProperties();

    @BeforeEach
    void setUp() {
        edgeProperties.getClp().setClientIdentifier("native_app");
        userAuthenticationService = new UserAuthenticationServiceImpl(
                oktaIdxClient,
                userAuthenticationSessionService,
                userAuthenticationAuditService,
                clpAuthExchangeClient,
                edgeProperties);
    }

    @Test
    @DisplayName("MFA required from Okta creates session and audits success")
    void login_mfaRequired() {
        List<MfaOptionBinding> bindings = List.of(
                new MfaOptionBinding("sms", "Phone (SMS)", "***", Map.of("id", "aut1", "methodType", "sms")));
        when(oktaIdxClient.login("bob", "secret"))
                .thenReturn(new IdxLoginResult.MfaRequired("state-okta", "verifier-okta", bindings));
        when(userAuthenticationSessionService.createSession("state-okta", "verifier-okta", "bob", bindings))
                .thenReturn("edge-sess-from-okta");

        var response = userAuthenticationService.login(
                UserLoginRequest.builder().username("bob").password("secret").build(),
                "172.16.0.1");

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getSessionId()).isEqualTo("edge-sess-from-okta");
        assertThat(response.getBody().getMfaOptions()).hasSize(1);
        assertThat(response.getBody().getMfaOptions().get(0).getType()).isEqualTo("sms");
        InOrder auditOrder = inOrder(userAuthenticationAuditService);
        auditOrder.verify(userAuthenticationAuditService).record("bob", "172.16.0.1", UserAuthenticationAuditService.OUTCOME_AUTH_INITIATED);
        auditOrder.verify(userAuthenticationAuditService).record("bob", "172.16.0.1", UserAuthenticationAuditService.OUTCOME_MFA_REQUIRED);
        verify(oktaIdxClient).login("bob", "secret");
    }

    @Test
    @DisplayName("Invalid credentials from Okta")
    void login_invalidCredentials() {
        when(oktaIdxClient.login("invalid", "x"))
                .thenReturn(new IdxLoginResult.Failure(IdxLoginResult.FailureKind.INVALID_CREDENTIALS));

        assertThatThrownBy(() -> userAuthenticationService.login(
                UserLoginRequest.builder().username("invalid").password("x").build(),
                "10.0.0.1"))
                .isInstanceOf(InvalidCredentialsException.class);

        InOrder auditOrder = inOrder(userAuthenticationAuditService);
        auditOrder.verify(userAuthenticationAuditService).record("invalid", "10.0.0.1", UserAuthenticationAuditService.OUTCOME_AUTH_INITIATED);
        auditOrder.verify(userAuthenticationAuditService).record("invalid", "10.0.0.1", UserAuthenticationAuditService.OUTCOME_FAILURE_INVALID_CREDENTIALS);
        verify(oktaIdxClient).login("invalid", "x");
    }

    @Test
    @DisplayName("Auth service error from Okta")
    void login_authServiceError() {
        when(oktaIdxClient.login("u", "p"))
                .thenReturn(new IdxLoginResult.Failure(IdxLoginResult.FailureKind.AUTH_SERVICE_ERROR));

        assertThatThrownBy(() -> userAuthenticationService.login(
                UserLoginRequest.builder().username("u").password("p").build(),
                "3.3.3.3"))
                .isInstanceOf(AuthServiceUnavailableException.class);

        InOrder auditOrder = inOrder(userAuthenticationAuditService);
        auditOrder.verify(userAuthenticationAuditService).record("u", "3.3.3.3", UserAuthenticationAuditService.OUTCOME_AUTH_INITIATED);
        auditOrder.verify(userAuthenticationAuditService).record("u", "3.3.3.3", UserAuthenticationAuditService.OUTCOME_FAILURE_AUTH_SERVICE_ERROR);
    }

    private static List<MfaOptionBinding> smsEmailBindings() {
        return List.of(
                new MfaOptionBinding("email", "Email", "e@hint", Map.of("id", "e1", "methodType", "email")),
                new MfaOptionBinding("sms", "Phone (SMS)", "+1 ***", Map.of("id", "s1", "methodType", "sms")));
    }

    private static UserAuthenticationSessionState sessionWithBindings(List<MfaOptionBinding> bindings) {
        return sessionWithBindings(bindings, false, null);
    }

    private static UserAuthenticationSessionState sessionWithBindings(
            List<MfaOptionBinding> bindings, boolean challengeInitiated, String activeMfaMethod) {
        return new UserAuthenticationSessionState(
                "state-h",
                "cv-h",
                "user@x.org",
                Instant.parse("2025-01-01T00:00:00Z"),
                bindings,
                0,
                challengeInitiated,
                activeMfaMethod);
    }

    @Test
    @DisplayName("MFA challenge: unknown session")
    void challenge_unknownSession_throwsSessionExpired() {
        when(userAuthenticationSessionService.get("edge-sess-missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userAuthenticationService.challenge(
                MfaChallengeRequest.builder().sessionId("edge-sess-missing").mfaMethod("sms").build(),
                CLIENT_IP_CHALLENGE))
                .isInstanceOf(SessionExpiredException.class);

        verify(userAuthenticationSessionService).get("edge-sess-missing");
        verifyNoInteractions(oktaIdxClient);
        verify(userAuthenticationAuditService).record(
                eq(""),
                eq(CLIENT_IP_CHALLENGE),
                eq(UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_SESSION_EXPIRED));
    }

    @Test
    @DisplayName("MFA challenge: empty MFA option list removes session")
    void challenge_emptyMfaOptions_removesAndThrowsSessionExpired() {
        when(userAuthenticationSessionService.get("edge-sess-1"))
                .thenReturn(Optional.of(sessionWithBindings(List.of())));

        assertThatThrownBy(() -> userAuthenticationService.challenge(
                MfaChallengeRequest.builder().sessionId("edge-sess-1").mfaMethod("sms").build(),
                CLIENT_IP_CHALLENGE))
                .isInstanceOf(SessionExpiredException.class);

        verify(userAuthenticationSessionService).remove("edge-sess-1");
        verify(userAuthenticationAuditService).record(
                eq("user@x.org"),
                eq(CLIENT_IP_CHALLENGE),
                eq(UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_SESSION_EXPIRED));
    }

    @Test
    @DisplayName("MFA challenge: null MFA option list removes session")
    void challenge_nullMfaOptions_removesAndThrowsSessionExpired() {
        when(userAuthenticationSessionService.get("edge-sess-2"))
                .thenReturn(Optional.of(new UserAuthenticationSessionState(
                        "st", "cv", "u", Instant.now(), null, 0, false, null)));

        assertThatThrownBy(() -> userAuthenticationService.challenge(
                MfaChallengeRequest.builder().sessionId("edge-sess-2").mfaMethod("sms").build(),
                CLIENT_IP_CHALLENGE))
                .isInstanceOf(SessionExpiredException.class);

        verify(userAuthenticationSessionService).remove("edge-sess-2");
        verify(userAuthenticationAuditService).record(
                eq("u"),
                eq(CLIENT_IP_CHALLENGE),
                eq(UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_SESSION_EXPIRED));
    }

    @Test
    @DisplayName("MFA challenge: blank mfa_method")
    void challenge_blankMfaMethod_throwsInvalidMfaMethod() {
        List<MfaOptionBinding> bindings = smsEmailBindings();
        when(userAuthenticationSessionService.get("edge-sess-3"))
                .thenReturn(Optional.of(sessionWithBindings(bindings)));

        assertThatThrownBy(() -> userAuthenticationService.challenge(
                MfaChallengeRequest.builder().sessionId("edge-sess-3").mfaMethod("   ").build(),
                CLIENT_IP_CHALLENGE))
                .isInstanceOf(InvalidMfaMethodException.class);
        verify(userAuthenticationAuditService).record(
                eq("user@x.org"),
                eq(CLIENT_IP_CHALLENGE),
                eq(UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_INVALID_METHOD));
    }

    @Test
    @DisplayName("MFA challenge: unknown factor type")
    void challenge_unknownMethod_throwsInvalidMfaMethod() {
        List<MfaOptionBinding> bindings = smsEmailBindings();
        when(userAuthenticationSessionService.get("edge-sess-4"))
                .thenReturn(Optional.of(sessionWithBindings(bindings)));

        assertThatThrownBy(() -> userAuthenticationService.challenge(
                MfaChallengeRequest.builder().sessionId("edge-sess-4").mfaMethod("totp").build(),
                CLIENT_IP_CHALLENGE))
                .isInstanceOf(InvalidMfaMethodException.class);

        verifyNoInteractions(oktaIdxClient);
        verify(userAuthenticationAuditService).record(
                eq("user@x.org"),
                eq(CLIENT_IP_CHALLENGE),
                eq(UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_INVALID_METHOD));
    }

    @Test
    @DisplayName("MFA challenge: Okta HTTP/service error maps to MFA_DELIVERY_FAILED")
    void challenge_authServiceUnavailable_throwsMfaDeliveryFailed() {
        List<MfaOptionBinding> bindings = smsEmailBindings();
        when(userAuthenticationSessionService.get("edge-sess-5"))
                .thenReturn(Optional.of(sessionWithBindings(bindings)));
        when(oktaIdxClient.challengeAuthenticator(eq("state-h"), any(MfaOptionBinding.class)))
                .thenThrow(new AuthServiceUnavailableException());

        assertThatThrownBy(() -> userAuthenticationService.challenge(
                MfaChallengeRequest.builder().sessionId("edge-sess-5").mfaMethod("sms").build(),
                CLIENT_IP_CHALLENGE))
                .isInstanceOfSatisfying(MfaDeliveryFailedException.class, ex -> {
                    assertThat(ex.getMfaOptions()).hasSize(1);
                    assertThat(ex.getMfaOptions().get(0).getType()).isEqualTo("email");
                });
        verify(userAuthenticationAuditService).record(
                eq("user@x.org"),
                eq(CLIENT_IP_CHALLENGE),
                eq(UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_DELIVERY));
    }

    @Test
    @DisplayName("MFA challenge: Okta delivery failure result")
    void challenge_deliveryFailed_throwsMfaDeliveryFailed() {
        List<MfaOptionBinding> bindings = smsEmailBindings();
        when(userAuthenticationSessionService.get("edge-sess-6"))
                .thenReturn(Optional.of(sessionWithBindings(bindings)));
        when(oktaIdxClient.challengeAuthenticator(eq("state-h"), any(MfaOptionBinding.class)))
                .thenReturn(new IdxChallengeResult.DeliveryFailed());

        assertThatThrownBy(() -> userAuthenticationService.challenge(
                MfaChallengeRequest.builder().sessionId("edge-sess-6").mfaMethod("email").build(),
                CLIENT_IP_CHALLENGE))
                .isInstanceOfSatisfying(MfaDeliveryFailedException.class, ex -> {
                    assertThat(ex.getMfaOptions()).hasSize(1);
                    assertThat(ex.getMfaOptions().get(0).getType()).isEqualTo("sms");
                });
        verify(userAuthenticationAuditService).record(
                eq("user@x.org"),
                eq(CLIENT_IP_CHALLENGE),
                eq(UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_DELIVERY));
    }

    @Test
    @DisplayName("MFA challenge: Okta session expired result removes Edge session")
    void challenge_oktaSessionExpired_removesAndThrowsSessionExpired() {
        List<MfaOptionBinding> bindings = smsEmailBindings();
        when(userAuthenticationSessionService.get("edge-sess-7"))
                .thenReturn(Optional.of(sessionWithBindings(bindings)));
        when(oktaIdxClient.challengeAuthenticator(eq("state-h"), any(MfaOptionBinding.class)))
                .thenReturn(new IdxChallengeResult.SessionExpired());

        assertThatThrownBy(() -> userAuthenticationService.challenge(
                MfaChallengeRequest.builder().sessionId("edge-sess-7").mfaMethod("sms").build(),
                CLIENT_IP_CHALLENGE))
                .isInstanceOf(SessionExpiredException.class);

        verify(userAuthenticationSessionService).remove("edge-sess-7");
        verify(userAuthenticationAuditService).record(
                eq("user@x.org"),
                eq(CLIENT_IP_CHALLENGE),
                eq(UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_SESSION_EXPIRED));
    }

    @Test
    @DisplayName("MFA challenge: success updates state and returns payload")
    void challenge_success_updatesSessionAndReturnsBody() {
        List<MfaOptionBinding> bindings = smsEmailBindings();
        when(userAuthenticationSessionService.get("edge-sess-8"))
                .thenReturn(Optional.of(sessionWithBindings(bindings)));
        when(oktaIdxClient.challengeAuthenticator(eq("state-h"), any(MfaOptionBinding.class)))
                .thenReturn(new IdxChallengeResult.Success("next-state-okta", "Code sent."));

        var response = userAuthenticationService.challenge(
                MfaChallengeRequest.builder().sessionId("edge-sess-8").mfaMethod("sms").build(),
                CLIENT_IP_CHALLENGE);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody()).isInstanceOf(MfaChallengeSuccessResponse.class);
        MfaChallengeSuccessResponse body = (MfaChallengeSuccessResponse) response.getBody();
        assertThat(body.getStatus()).isEqualTo("mfa_sent");
        assertThat(body.getSessionId()).isEqualTo("edge-sess-8");
        assertThat(body.getMfaMethod()).isEqualTo("sms");
        assertThat(body.getMessage()).isEqualTo("Code sent.");
        verify(userAuthenticationSessionService).updateStateAfterChallenge("edge-sess-8", "next-state-okta", "sms");
        verify(userAuthenticationAuditService).recordMfaCodeSent(eq("user@x.org"), eq(CLIENT_IP_CHALLENGE), eq("sms"), eq(false));
    }

    @Test
    @DisplayName("MFA challenge resend: no prior challenge returns NO_ACTIVE_CHALLENGE")
    void challenge_resendWithoutPriorChallenge_throwsNoActiveChallenge() {
        List<MfaOptionBinding> bindings = smsEmailBindings();
        when(userAuthenticationSessionService.get("edge-sess-resend-1"))
                .thenReturn(Optional.of(sessionWithBindings(bindings)));

        assertThatThrownBy(() -> userAuthenticationService.challenge(
                        MfaChallengeRequest.builder()
                                .sessionId("edge-sess-resend-1")
                                .mfaMethod("sms")
                                .resend(true)
                                .build(),
                        CLIENT_IP_CHALLENGE))
                .isInstanceOf(NoActiveChallengeException.class);

        verifyNoInteractions(oktaIdxClient);
        verify(userAuthenticationAuditService).record(
                eq("user@x.org"),
                eq(CLIENT_IP_CHALLENGE),
                eq(UserAuthenticationAuditService.OUTCOME_FAILURE_NO_ACTIVE_CHALLENGE));
    }

    @Test
    @DisplayName("MFA challenge resend: wrong active factor returns NO_ACTIVE_CHALLENGE")
    void challenge_resendWrongActiveFactor_throwsNoActiveChallenge() {
        List<MfaOptionBinding> bindings = smsEmailBindings();
        when(userAuthenticationSessionService.get("edge-sess-resend-wrong-factor"))
                .thenReturn(Optional.of(sessionWithBindings(bindings, true, "sms")));

        assertThatThrownBy(() -> userAuthenticationService.challenge(
                        MfaChallengeRequest.builder()
                                .sessionId("edge-sess-resend-wrong-factor")
                                .mfaMethod("email")
                                .resend(true)
                                .build(),
                        CLIENT_IP_CHALLENGE))
                .isInstanceOf(NoActiveChallengeException.class);

        verifyNoInteractions(oktaIdxClient);
        verify(userAuthenticationAuditService).record(
                eq("user@x.org"),
                eq(CLIENT_IP_CHALLENGE),
                eq(UserAuthenticationAuditService.OUTCOME_FAILURE_NO_ACTIVE_CHALLENGE));
    }

    @Test
    @DisplayName("MFA challenge resend: success updates state and returns mfa_resent")
    void challenge_resend_success() {
        List<MfaOptionBinding> bindings = smsEmailBindings();
        when(userAuthenticationSessionService.get("edge-sess-resend-2"))
                .thenReturn(Optional.of(sessionWithBindings(bindings, true, "sms")));
        when(oktaIdxClient.resendChallenge("state-h"))
                .thenReturn(new IdxChallengeResult.Success("resent-state", "Verification code sent to +1 *** 1234."));

        var response = userAuthenticationService.challenge(
                MfaChallengeRequest.builder()
                        .sessionId("edge-sess-resend-2")
                        .mfaMethod("sms")
                        .resend(true)
                        .build(),
                CLIENT_IP_CHALLENGE);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        MfaChallengeSuccessResponse body = (MfaChallengeSuccessResponse) response.getBody();
        assertThat(body.getStatus()).isEqualTo("mfa_resent");
        assertThat(body.getMessage()).isEqualTo("New verification code sent to +1 ***.");
        verify(oktaIdxClient).resendChallenge("state-h");
        verify(oktaIdxClient, org.mockito.Mockito.never()).challengeAuthenticator(any(), any());
        verify(userAuthenticationSessionService).updateStateAfterChallenge("edge-sess-resend-2", "resent-state", "sms");
        verify(userAuthenticationAuditService).recordMfaCodeSent(eq("user@x.org"), eq(CLIENT_IP_CHALLENGE), eq("sms"), eq(true));
    }

    @Test
    @DisplayName("MFA challenge resend: generic Okta message uses session factor hint")
    void challenge_resend_genericOktaMessage_usesBindingHint() {
        List<MfaOptionBinding> bindings = smsEmailBindings();
        when(userAuthenticationSessionService.get("edge-sess-resend-4"))
                .thenReturn(Optional.of(sessionWithBindings(bindings, true, "sms")));
        when(oktaIdxClient.resendChallenge("state-h"))
                .thenReturn(new IdxChallengeResult.Success("resent-state", "New verification code sent."));

        var response = userAuthenticationService.challenge(
                MfaChallengeRequest.builder()
                        .sessionId("edge-sess-resend-4")
                        .mfaMethod("sms")
                        .resend(true)
                        .build(),
                CLIENT_IP_CHALLENGE);

        MfaChallengeSuccessResponse body = (MfaChallengeSuccessResponse) response.getBody();
        assertThat(body.getMessage()).isEqualTo("New verification code sent to +1 ***.");
    }

    @Test
    @DisplayName("MFA challenge resend: Okta rate limit maps to TOO_MANY_REQUESTS")
    void challenge_resend_rateLimited_throwsMfaResendRateLimited() {
        List<MfaOptionBinding> bindings = smsEmailBindings();
        when(userAuthenticationSessionService.get("edge-sess-resend-5"))
                .thenReturn(Optional.of(sessionWithBindings(bindings, true, "sms")));
        when(oktaIdxClient.resendChallenge("state-h"))
                .thenReturn(new IdxChallengeResult.DeliveryRateLimited(
                        "An SMS message was recently sent. Please wait 30 seconds before trying again."));

        assertThatThrownBy(() -> userAuthenticationService.challenge(
                        MfaChallengeRequest.builder()
                                .sessionId("edge-sess-resend-5")
                                .mfaMethod("sms")
                                .resend(true)
                                .build(),
                        CLIENT_IP_CHALLENGE))
                .isInstanceOfSatisfying(MfaResendRateLimitedException.class, ex -> {
                    assertThat(ex.getMessage())
                            .isEqualTo("An SMS message was recently sent. Please wait 30 seconds before trying again.");
                    assertThat(ex.getMfaOptions()).hasSize(2);
                    assertThat(ex.getMfaOptions()).extracting(MfaOptionResponse::getType)
                            .containsExactly("email", "sms");
                });
        verify(userAuthenticationAuditService).record(
                eq("user@x.org"),
                eq(CLIENT_IP_CHALLENGE),
                eq(UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_RESEND_RATE_LIMITED));
    }

    @Test
    @DisplayName("MFA challenge initial send: Okta rate limit still maps to MFA_DELIVERY_FAILED")
    void challenge_initialSend_rateLimited_throwsMfaDeliveryFailed() {
        List<MfaOptionBinding> bindings = smsEmailBindings();
        when(userAuthenticationSessionService.get("edge-sess-rate-1"))
                .thenReturn(Optional.of(sessionWithBindings(bindings)));
        when(oktaIdxClient.challengeAuthenticator(eq("state-h"), any(MfaOptionBinding.class)))
                .thenReturn(new IdxChallengeResult.DeliveryRateLimited(null));

        assertThatThrownBy(() -> userAuthenticationService.challenge(
                        MfaChallengeRequest.builder().sessionId("edge-sess-rate-1").mfaMethod("sms").build(),
                        CLIENT_IP_CHALLENGE))
                .isInstanceOf(MfaDeliveryFailedException.class);
        verify(userAuthenticationAuditService).record(
                eq("user@x.org"),
                eq(CLIENT_IP_CHALLENGE),
                eq(UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_DELIVERY));
    }

    @Test
    @DisplayName("MFA challenge resend: Okta session expired removes Edge session")
    void challenge_resend_oktaSessionExpired_removesAndThrowsSessionExpired() {
        List<MfaOptionBinding> bindings = smsEmailBindings();
        when(userAuthenticationSessionService.get("edge-sess-resend-3"))
                .thenReturn(Optional.of(sessionWithBindings(bindings, true, "sms")));
        when(oktaIdxClient.resendChallenge("state-h")).thenReturn(new IdxChallengeResult.SessionExpired());

        assertThatThrownBy(() -> userAuthenticationService.challenge(
                        MfaChallengeRequest.builder()
                                .sessionId("edge-sess-resend-3")
                                .mfaMethod("sms")
                                .resend(true)
                                .build(),
                        CLIENT_IP_CHALLENGE))
                .isInstanceOf(SessionExpiredException.class);

        verify(userAuthenticationSessionService).remove("edge-sess-resend-3");
    }

    @Test
    @DisplayName("Token refresh: returns Cognito tokens and audits success")
    void refresh_success() {
        when(clpAuthExchangeClient.exchangeRefreshTokenForCognitoSession(eq("rt"), eq("native_app")))
                .thenReturn(MfaVerifySuccessResponse.builder()
                        .status("authenticated")
                        .accessToken("at")
                        .idToken(jwtWithRefreshClaims("Okta_00u1z9tt1apKSHly51d8", "alice@example.com"))
                        .tokenType("Bearer")
                        .expiresIn(3600L)
                        .refreshToken("new-rt")
                        .build());

        var response = userAuthenticationService.refresh(
                TokenRefreshRequest.builder().refreshToken("rt").clientIdentifier("native_app").build(),
                CLIENT_IP_CHALLENGE);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        verify(userAuthenticationAuditService).recordTokenRefresh(
                eq("Okta_00u1z9tt1apKSHly51d8"),
                eq("alice@example.com"),
                eq("native_app"),
                eq(CLIENT_IP_CHALLENGE),
                eq(true),
                eq(null));
    }

    private static String jwtWithRefreshClaims(String cognitoUsername, String email) {
        String payload = "{\"cognito:username\":\"" + cognitoUsername + "\",\"email\":\"" + email + "\"}";
        return "x." + Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes()) + ".y";
    }

    @Test
    @DisplayName("Token refresh: unknown client_identifier audits failure")
    void refresh_invalidClient() {
        assertThatThrownBy(() -> userAuthenticationService.refresh(
                TokenRefreshRequest.builder().refreshToken("rt").clientIdentifier("other_tablet").build(),
                CLIENT_IP_CHALLENGE))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_CLIENT");

        verify(userAuthenticationAuditService).recordTokenRefresh(
                eq(""), eq(""), eq("other_tablet"), eq(CLIENT_IP_CHALLENGE), eq(false), eq("INVALID_CLIENT"));
    }

    @Test
    @DisplayName("Token refresh: missing refresh_token returns MISSING_REFRESH_TOKEN")
    void refresh_missingRefreshToken() {
        assertThatThrownBy(() -> userAuthenticationService.refresh(
                TokenRefreshRequest.builder().clientIdentifier("native_app").build(),
                CLIENT_IP_CHALLENGE))
                .isInstanceOf(BaseException.class)
                .hasMessage("'refresh_token' is required")
                .hasFieldOrPropertyWithValue("errorCode", "MISSING_REFRESH_TOKEN");

        verify(userAuthenticationAuditService).recordTokenRefresh(
                eq(""), eq(""), eq("native_app"), eq(CLIENT_IP_CHALLENGE), eq(false), eq("MISSING_REFRESH_TOKEN"));
    }

    @Test
    @DisplayName("Token refresh: cloud unavailable audits AUTH_SERVICE_UNAVAILABLE")
    void refresh_cloudUnavailable() {
        when(clpAuthExchangeClient.exchangeRefreshTokenForCognitoSession(any(), any()))
                .thenThrow(new AuthServiceUnavailableException());

        assertThatThrownBy(() -> userAuthenticationService.refresh(
                TokenRefreshRequest.builder().refreshToken("rt").clientIdentifier("native_app").build(),
                CLIENT_IP_CHALLENGE))
                .isInstanceOf(AuthServiceUnavailableException.class);

        verify(userAuthenticationAuditService).recordTokenRefresh(
                eq(""), eq(""), eq("native_app"), eq(CLIENT_IP_CHALLENGE), eq(false), eq("AUTH_SERVICE_UNAVAILABLE"));
    }
}
