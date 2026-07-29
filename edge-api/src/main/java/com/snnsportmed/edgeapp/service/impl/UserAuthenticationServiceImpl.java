package com.snnsportmed.edgeapp.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.dto.request.MfaChallengeRequest;
import com.snnsportmed.edgeapp.dto.request.MfaVerifyRequest;
import com.snnsportmed.edgeapp.dto.request.TokenRefreshRequest;
import com.snnsportmed.edgeapp.dto.response.MfaVerifySuccessResponse;
import com.snnsportmed.edgeapp.dto.response.MfaChallengeSuccessResponse;
import com.snnsportmed.edgeapp.dto.response.MfaOptionResponse;
import com.snnsportmed.edgeapp.exception.InvalidMfaCodeException;
import com.snnsportmed.edgeapp.exception.InvalidMfaMethodException;
import com.snnsportmed.edgeapp.exception.MfaDeliveryFailedException;
import com.snnsportmed.edgeapp.exception.MfaResendRateLimitedException;
import com.snnsportmed.edgeapp.exception.MfaLockedException;
import com.snnsportmed.edgeapp.exception.NoActiveChallengeException;
import com.snnsportmed.edgeapp.exception.SessionExpiredException;
import com.snnsportmed.edgeapp.okta.IdxChallengeResult;
import com.snnsportmed.edgeapp.okta.IdxMfaAnswerResult;
import com.snnsportmed.edgeapp.okta.IdxLoginResult;
import com.snnsportmed.edgeapp.okta.MfaOptionBinding;
import com.snnsportmed.edgeapp.okta.OktaIdxClient;
import com.snnsportmed.edgeapp.dto.request.UserLoginRequest;
import com.snnsportmed.edgeapp.dto.response.LoginMfaRequiredResponse;
import com.snnsportmed.edgeapp.exception.AuthServiceUnavailableException;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.exception.InvalidCredentialsException;
import com.snnsportmed.edgeapp.service.ClpAuthExchangeClient;
import com.snnsportmed.edgeapp.service.UserAuthenticationAuditService;
import com.snnsportmed.edgeapp.service.UserAuthenticationService;
import com.snnsportmed.edgeapp.service.UserAuthenticationSessionService;
import com.snnsportmed.edgeapp.service.UserAuthenticationSessionState;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class UserAuthenticationServiceImpl implements UserAuthenticationService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final OktaIdxClient oktaIdxClient;
    private final UserAuthenticationSessionService userAuthenticationSessionService;
    private final UserAuthenticationAuditService userAuthenticationAuditService;
    private final ClpAuthExchangeClient clpAuthExchangeClient;
    private final EdgeProperties edgeProperties;

    @Override
    public ResponseEntity<LoginMfaRequiredResponse> login(UserLoginRequest request, String clientIp) {
        userAuthenticationAuditService.record(
                request.getUsername(), clientIp, UserAuthenticationAuditService.OUTCOME_AUTH_INITIATED);
        IdxLoginResult result;
        try {
            result = oktaIdxClient.login(request.getUsername(), request.getPassword());
        } catch (AuthServiceUnavailableException e) {
            userAuthenticationAuditService.record(
                    request.getUsername(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_AUTH_SERVICE_ERROR);
            throw e;
        }

        if (result instanceof IdxLoginResult.Failure failure) {
            String outcome = switch (failure.kind()) {
                case INVALID_CREDENTIALS -> UserAuthenticationAuditService.OUTCOME_FAILURE_INVALID_CREDENTIALS;
                case AUTH_SERVICE_ERROR -> UserAuthenticationAuditService.OUTCOME_FAILURE_AUTH_SERVICE_ERROR;
            };
            userAuthenticationAuditService.record(request.getUsername(), clientIp, outcome);
            switch (failure.kind()) {
                case INVALID_CREDENTIALS -> throw new InvalidCredentialsException();
                case AUTH_SERVICE_ERROR -> throw new AuthServiceUnavailableException();
            }
        }

        if (result instanceof IdxLoginResult.MfaRequired mfa) {
            String sessionId = userAuthenticationSessionService.createSession(
                    mfa.stateHandle(), mfa.codeVerifier(), request.getUsername(), mfa.mfaOptions());
            userAuthenticationAuditService.record(request.getUsername(), clientIp, UserAuthenticationAuditService.OUTCOME_MFA_REQUIRED);

            return ResponseEntity.ok(LoginMfaRequiredResponse.builder()
                    .status("mfa_required")
                    .sessionId(sessionId)
                    .mfaOptions(mfa.mfaOptions().stream().map(MfaOptionBinding::toMfaOptionResponse).toList())
                    .build());
        }

        throw new IllegalStateException("Unexpected IdxLoginResult: " + result);
    }

    @Override
    public ResponseEntity<?> challenge(MfaChallengeRequest request, String clientIp) {
        Optional<UserAuthenticationSessionState> opt = userAuthenticationSessionService.get(request.getSessionId());
        if (opt.isEmpty()) {
            userAuthenticationAuditService.record("", clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_SESSION_EXPIRED);
            throw new SessionExpiredException();
        }
        UserAuthenticationSessionState state = opt.get();
        List<MfaOptionBinding> bindings = state.mfaOptions();
        if (bindings == null || bindings.isEmpty()) {
            userAuthenticationSessionService.remove(request.getSessionId());
            userAuthenticationAuditService.record(state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_SESSION_EXPIRED);
            throw new SessionExpiredException();
        }
        List<MfaOptionResponse> optionViews = bindings.stream().map(MfaOptionBinding::toMfaOptionResponse).toList();
        String wanted = normalizeMethod(request.getMfaMethod());
        if (!StringUtils.hasText(wanted)) {
            userAuthenticationAuditService.record(state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_INVALID_METHOD);
            throw new InvalidMfaMethodException(optionViews);
        }
        MfaOptionBinding selected = bindings.stream()
                .filter(b -> wanted.equals(normalizeMethod(b.type())))
                .findFirst()
                .orElse(null);
        if (selected == null) {
            userAuthenticationAuditService.record(state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_INVALID_METHOD);
            throw new InvalidMfaMethodException(optionViews);
        }
        List<MfaOptionResponse> alternativeOptionViews = bindings.stream()
                .filter(b -> !normalizeMethod(b.type()).equals(normalizeMethod(selected.type())))
                .map(MfaOptionBinding::toMfaOptionResponse)
                .toList();
        boolean resend = Boolean.TRUE.equals(request.getResend());
        if (resend) {
            String activeMfaMethod = StringUtils.hasText(state.activeMfaMethod())
                    ? normalizeMethod(state.activeMfaMethod())
                    : null;
            boolean noChallengeForRequestedFactor = !state.mfaChallengeInitiated()
                    || (activeMfaMethod != null && !wanted.equals(activeMfaMethod));
            if (noChallengeForRequestedFactor) {
                userAuthenticationAuditService.record(
                        state.username(),
                        clientIp,
                        UserAuthenticationAuditService.OUTCOME_FAILURE_NO_ACTIVE_CHALLENGE);
                throw new NoActiveChallengeException();
            }
        }

        IdxChallengeResult result;
        try {
            result = resend
                    ? oktaIdxClient.resendChallenge(state.stateHandle())
                    : oktaIdxClient.challengeAuthenticator(state.stateHandle(), selected);
        } catch (AuthServiceUnavailableException e) {
            userAuthenticationAuditService.record(state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_DELIVERY);
            throw new MfaDeliveryFailedException(alternativeOptionViews);
        }
        if (result instanceof IdxChallengeResult.Success success) {
            String mfaMethod = normalizeMethod(selected.type());
            userAuthenticationSessionService.updateStateAfterChallenge(
                    request.getSessionId(), success.newStateHandle(), mfaMethod);
            userAuthenticationAuditService.recordMfaCodeSent(state.username(), clientIp, mfaMethod, resend);
            return ResponseEntity.ok(MfaChallengeSuccessResponse.builder()
                    .status(resend ? "mfa_resent" : "mfa_sent")
                    .sessionId(request.getSessionId())
                    .mfaMethod(mfaMethod)
                    .message(formatChallengeMessage(success.message(), selected, resend))
                    .build());
        }
        if (result instanceof IdxChallengeResult.SessionExpired) {
            userAuthenticationSessionService.remove(request.getSessionId());
            userAuthenticationAuditService.record(state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_SESSION_EXPIRED);
            throw new SessionExpiredException();
        }
        if (result instanceof IdxChallengeResult.DeliveryRateLimited rateLimited) {
            if (resend) {
                userAuthenticationAuditService.record(
                        state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_RESEND_RATE_LIMITED);
                throw new MfaResendRateLimitedException(optionViews, rateLimited.message());
            }
        }
        userAuthenticationAuditService.record(state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_DELIVERY);
        throw new MfaDeliveryFailedException(alternativeOptionViews);
    }

    @Override
    public ResponseEntity<?> verify(MfaVerifyRequest request, String clientIp) {
        Optional<UserAuthenticationSessionState> opt = userAuthenticationSessionService.get(request.getSessionId());
        if (opt.isEmpty()) {
            userAuthenticationAuditService.record("", clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_SESSION_EXPIRED);
            throw new SessionExpiredException();
        }
        UserAuthenticationSessionState state = opt.get();

        IdxMfaAnswerResult answer;
        try {
            answer = oktaIdxClient.answerChallenge(state.stateHandle(), request.getMfaCode());
        } catch (AuthServiceUnavailableException e) {
            userAuthenticationAuditService.record(state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_AUTH_SERVICE_ERROR);
            throw e;
        }

        if (answer instanceof IdxMfaAnswerResult.SessionExpired) {
            userAuthenticationSessionService.remove(request.getSessionId());
            userAuthenticationAuditService.record(state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_SESSION_EXPIRED);
            throw new SessionExpiredException();
        }
        if (answer instanceof IdxMfaAnswerResult.AuthServiceFailure) {
            userAuthenticationAuditService.record(state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_AUTH_SERVICE_ERROR);
            throw new AuthServiceUnavailableException();
        }
        if (answer instanceof IdxMfaAnswerResult.MfaLockedOut) {
            userAuthenticationSessionService.remove(request.getSessionId());
            userAuthenticationAuditService.record(state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_LOCKED);
            throw new MfaLockedException();
        }
        if (answer instanceof IdxMfaAnswerResult.WrongPasscode wrong) {
            if (StringUtils.hasText(wrong.newStateHandle())) {
                userAuthenticationSessionService.updateStateAfterMfaAnswer(request.getSessionId(), wrong.newStateHandle());
            }
            Optional<Integer> failedStep = userAuthenticationSessionService.incrementFailedMfaAttempts(request.getSessionId());
            if (failedStep.isEmpty()) {
                throw new SessionExpiredException();
            }
            int failed = failedStep.get();
            int max = edgeProperties.getSession().getMfaMaxAttempts();
            if (failed > max) {
                userAuthenticationSessionService.remove(request.getSessionId());
                userAuthenticationAuditService.record(state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_MFA_LOCKED);
                throw new MfaLockedException();
            }
            int remaining = max - failed;
            userAuthenticationAuditService.record(
                    state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_INVALID_MFA_CODE);
            throw new InvalidMfaCodeException(remaining);
        }

        if (answer instanceof IdxMfaAnswerResult.Success success) {
            try {
                var oktaTokens = oktaIdxClient.exchangeInteractionCode(
                        success.interactionCode(), state.codeVerifier(), success.tokenEndpointUrl());
                MfaVerifySuccessResponse tokens = clpAuthExchangeClient.exchangeOktaIdTokenForCognitoSession(oktaTokens.idToken());
                userAuthenticationSessionService.remove(request.getSessionId());
                userAuthenticationAuditService.recordAuthenticationSuccess(state.username(), clientIp);
                return ResponseEntity.ok(tokens);
            } catch (AuthServiceUnavailableException e) {
                userAuthenticationAuditService.record(state.username(), clientIp, UserAuthenticationAuditService.OUTCOME_FAILURE_AUTH_SERVICE_ERROR);
                throw e;
            }
        }

        throw new IllegalStateException("Unexpected IdxMfaAnswerResult: " + answer);
    }

    @Override
    public ResponseEntity<?> refresh(TokenRefreshRequest request, String clientIp) {
        String ip = clientIp == null ? "" : clientIp;

        if (request == null) {
            userAuthenticationAuditService.recordTokenRefresh("", "", "", ip, false, "MISSING_REFRESH_TOKEN");
            throw new BaseException(
                    "'refresh_token' is required",
                    HttpStatus.BAD_REQUEST,
                    "MISSING_REFRESH_TOKEN",
                    true,
                    false);
        }

        String cid = request.getClientIdentifier() != null ? request.getClientIdentifier().trim() : "";

        if (!StringUtils.hasText(request.getRefreshToken())) {
            userAuthenticationAuditService.recordTokenRefresh("", "", cid, ip, false, "MISSING_REFRESH_TOKEN");
            throw new BaseException(
                    "'refresh_token' is required",
                    HttpStatus.BAD_REQUEST,
                    "MISSING_REFRESH_TOKEN",
                    true,
                    false);
        }
        if (!StringUtils.hasText(cid)) {
            userAuthenticationAuditService.recordTokenRefresh("", "", "", ip, false, "MISSING_CLIENT_IDENTIFIER");
            throw new BaseException(
                    "client_identifier is required",
                    HttpStatus.BAD_REQUEST,
                    "MISSING_CLIENT_IDENTIFIER",
                    true,
                    false);
        }

        String configuredClientId = edgeProperties.getClp().getClientIdentifier();
        if (!StringUtils.hasText(configuredClientId)) {
            userAuthenticationAuditService.recordTokenRefresh("", "", cid, ip, false, "AUTH_SERVICE_UNAVAILABLE");
            throw new AuthServiceUnavailableException();
        }
        if (!configuredClientId.trim().equals(cid)) {
            userAuthenticationAuditService.recordTokenRefresh("", "", cid, ip, false, "INVALID_CLIENT");
            throw new BaseException(
                    "Unknown client_identifier: " + cid,
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CLIENT",
                    true,
                    false);
        }

        try {
            MfaVerifySuccessResponse tokens = clpAuthExchangeClient.exchangeRefreshTokenForCognitoSession(
                    request.getRefreshToken().trim(), cid);
            RefreshAuditIdentity identity = refreshSuccessAuditIdentity(tokens);
            userAuthenticationAuditService.recordTokenRefresh(
                    identity.actor(), identity.user(), cid, ip, true, null);
            return ResponseEntity.ok(tokens);
        } catch (AuthServiceUnavailableException ex) {
            userAuthenticationAuditService.recordTokenRefresh("", "", cid, ip, false, "AUTH_SERVICE_UNAVAILABLE");
            throw ex;
        } catch (BaseException ex) {
            userAuthenticationAuditService.recordTokenRefresh("", "", cid, ip, false, ex.getErrorCode());
            throw ex;
        }
    }

    private static String normalizeMethod(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    private static String formatChallengeMessage(String oktaMessage, MfaOptionBinding selected, boolean resend) {
        if (!resend) {
            return oktaMessage;
        }
        String hint = selected != null ? selected.hint() : "";
        if (StringUtils.hasText(hint)) {
            return "New verification code sent to " + hint + ".";
        }
        if (StringUtils.hasText(oktaMessage) && oktaMessage.startsWith("Verification code sent")) {
            return "New verification code sent" + oktaMessage.substring("Verification code sent".length());
        }
        if (StringUtils.hasText(oktaMessage) && oktaMessage.toLowerCase(Locale.ROOT).contains("sent to")) {
            return oktaMessage;
        }
        return StringUtils.hasText(oktaMessage) ? oktaMessage : "New verification code sent.";
    }

    private static RefreshAuditIdentity refreshSuccessAuditIdentity(MfaVerifySuccessResponse tokens) {
        if (tokens == null) {
            return new RefreshAuditIdentity("", "");
        }
        return new RefreshAuditIdentity(
                cognitoUsernameFromIdToken(tokens.getIdToken()),
                emailFromIdToken(tokens.getIdToken()));
    }

    static String emailFromIdToken(String idToken) {
        return stringClaimFromIdToken(idToken, "email");
    }

    static String cognitoUsernameFromIdToken(String idToken) {
        return stringClaimFromIdToken(idToken, "cognito:username");
    }

    private static String stringClaimFromIdToken(String idToken, String claimName) {
        if (!StringUtils.hasText(idToken)) {
            return "";
        }
        try {
            String[] parts = idToken.split("\\.");
            if (parts.length < 2) {
                return "";
            }
            byte[] jsonBytes = Base64.getUrlDecoder().decode(parts[1]);
            JsonNode root = OBJECT_MAPPER.readTree(jsonBytes);
            if (root == null || !root.hasNonNull(claimName)) {
                return "";
            }
            String value = root.get(claimName).asText("");
            return StringUtils.hasText(value) ? value.trim() : "";
        } catch (IllegalArgumentException | IOException e) {
            return "";
        }
    }

    private record RefreshAuditIdentity(String actor, String user) {}
}
