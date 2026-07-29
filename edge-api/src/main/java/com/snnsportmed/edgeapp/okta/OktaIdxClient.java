package com.snnsportmed.edgeapp.okta;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.snnsportmed.edgeapp.config.OktaProperties;
import com.snnsportmed.edgeapp.exception.AuthServiceUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class OktaIdxClient {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final WebClient oktaWebClient;
    private final OktaProperties oktaProperties;
    private final ObjectMapper objectMapper;

    public IdxLoginResult login(String username, String password) {
        var okta = oktaProperties;
        if (!StringUtils.hasText(okta.getDomain()) || !StringUtils.hasText(okta.getClientId())
                || !StringUtils.hasText(okta.getClientSecret())) {
            log.warn("Okta IDX skipped: missing domain, client id, or client secret in configuration");
            throw new AuthServiceUnavailableException();
        }

        String issuerBase = OktaIdxConstants.HTTPS_PREFIX + okta.getDomain() + OktaIdxConstants.OAUTH2_PATH_PREFIX
                + okta.getAuthorizationServerId();
        String idxBase = OktaIdxConstants.HTTPS_PREFIX + okta.getDomain() + OktaIdxConstants.IDX_BASE_PATH;
        Duration timeout = okta.getRequestTimeout().plusSeconds(2);
        String scope = StringUtils.hasText(okta.getScopes()) ? okta.getScopes() : OktaIdxConstants.DEFAULT_SCOPE;

        try {
            String codeVerifier = newPkceVerifier();
            String codeChallenge = pkceChallengeS256(codeVerifier);
            String state = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(randomBytes(32));

            MultiValueMap<String, String> interactForm = new LinkedMultiValueMap<>();
            interactForm.add(OktaIdxConstants.FORM_CLIENT_ID, okta.getClientId());
            interactForm.add(OktaIdxConstants.FORM_SCOPE, scope);
            interactForm.add(OktaIdxConstants.FORM_RESPONSE_TYPE, OktaIdxConstants.RESPONSE_TYPE_CODE);
            interactForm.add(OktaIdxConstants.FORM_REDIRECT_URI, okta.getRedirectUri());
            interactForm.add(OktaIdxConstants.FORM_CODE_CHALLENGE_METHOD, OktaIdxConstants.PKCE_METHOD_S256);
            interactForm.add(OktaIdxConstants.FORM_CODE_CHALLENGE, codeChallenge);
            interactForm.add(OktaIdxConstants.FORM_STATE, state);

            JsonNode interactJson = postInteractForm(issuerBase + OktaIdxConstants.INTERACT_PATH, interactForm, timeout);
            String interactionHandle = textOrNull(interactJson, OktaIdxConstants.JSON_INTERACTION_HANDLE_RESPONSE);
            if (!StringUtils.hasText(interactionHandle)) {
                log.warn("Okta interact response missing interaction_handle");
                return new IdxLoginResult.Failure(IdxLoginResult.FailureKind.AUTH_SERVICE_ERROR);
            }

            Map<String, Object> introspectBody = Map.of(OktaIdxConstants.JSON_INTERACTION_HANDLE_REQUEST, interactionHandle);
            JsonNode introJson = postJson(idxBase + OktaIdxConstants.INTROSPECT_PATH, introspectBody, timeout);
            String stateHandle = textOrNull(introJson, OktaIdxConstants.JSON_STATE_HANDLE);
            if (!StringUtils.hasText(stateHandle)) {
                log.warn("Okta introspect response missing stateHandle");
                return new IdxLoginResult.Failure(IdxLoginResult.FailureKind.AUTH_SERVICE_ERROR);
            }

            Map<String, Object> identifyBody = new LinkedHashMap<>();
            identifyBody.put(OktaIdxConstants.JSON_STATE_HANDLE, stateHandle);
            identifyBody.put(OktaIdxConstants.JSON_IDENTIFIER, username);
            identifyBody.put(OktaIdxConstants.JSON_CREDENTIALS, Map.of(OktaIdxConstants.JSON_PASSCODE, password));

            JsonNode identifyJson = postJson(idxBase + OktaIdxConstants.IDENTIFY_PATH, identifyBody, timeout);
            return parseIdentifyResponse(identifyJson, codeVerifier);
        } catch (AuthServiceUnavailableException e) {
            throw e;
        } catch (Exception e) {
            log.error("Okta IDX login failed", e);
            throw new AuthServiceUnavailableException(e);
        }
    }

    public IdxChallengeResult resendChallenge(String stateHandle) {
        var okta = oktaProperties;
        if (!StringUtils.hasText(okta.getDomain()) || !StringUtils.hasText(okta.getClientId())
                || !StringUtils.hasText(okta.getClientSecret())) {
            log.warn("Okta IDX challenge resend skipped: missing domain, client id, or client secret");
            return new IdxChallengeResult.DeliveryFailed();
        }
        if (!StringUtils.hasText(stateHandle)) {
            return new IdxChallengeResult.DeliveryFailed();
        }
        String idxBase = OktaIdxConstants.HTTPS_PREFIX + okta.getDomain() + OktaIdxConstants.IDX_BASE_PATH;
        Duration timeout = okta.getRequestTimeout().plusSeconds(2);
        try {
            Map<String, Object> body = Map.of(OktaIdxConstants.JSON_STATE_HANDLE, stateHandle);
            return executeChallengeRequest(idxBase + OktaIdxConstants.CHALLENGE_RESEND_PATH, body, timeout, null);
        } catch (AuthServiceUnavailableException e) {
            throw e;
        } catch (Exception e) {
            log.error("Okta IDX challenge resend failed", e);
            throw new AuthServiceUnavailableException(e);
        }
    }

    public IdxChallengeResult challengeAuthenticator(String stateHandle, MfaOptionBinding binding) {
        var okta = oktaProperties;
        if (!StringUtils.hasText(okta.getDomain()) || !StringUtils.hasText(okta.getClientId())
                || !StringUtils.hasText(okta.getClientSecret())) {
            log.warn("Okta IDX challenge skipped: missing domain, client id, or client secret");
            return new IdxChallengeResult.DeliveryFailed();
        }
        if (binding == null || binding.challengeAuthenticatorBody() == null || binding.challengeAuthenticatorBody().isEmpty()) {
            log.warn("Okta IDX challenge skipped: empty authenticator payload");
            return new IdxChallengeResult.DeliveryFailed();
        }
        String idxBase = OktaIdxConstants.HTTPS_PREFIX + okta.getDomain() + OktaIdxConstants.IDX_BASE_PATH;
        Duration timeout = okta.getRequestTimeout().plusSeconds(2);
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put(OktaIdxConstants.JSON_STATE_HANDLE, stateHandle);
            body.put(OktaIdxConstants.JSON_AUTHENTICATOR, binding.challengeAuthenticatorBody());
            return executeChallengeRequest(idxBase + OktaIdxConstants.CHALLENGE_PATH, body, timeout, binding);
        } catch (AuthServiceUnavailableException e) {
            throw e;
        } catch (Exception e) {
            log.error("Okta IDX challenge failed", e);
            throw new AuthServiceUnavailableException(e);
        }
    }

    /**
     * Submits the MFA OTP to IDX {@code /challenge/answer}, yielding an interaction code on success.
     */
    public IdxMfaAnswerResult answerChallenge(String stateHandle, String passcode) {
        var okta = oktaProperties;
        if (!StringUtils.hasText(okta.getDomain()) || !StringUtils.hasText(okta.getClientId())
                || !StringUtils.hasText(okta.getClientSecret())) {
            log.warn("Okta IDX answer skipped: missing domain, client id, or client secret");
            return new IdxMfaAnswerResult.AuthServiceFailure();
        }
        if (!StringUtils.hasText(stateHandle) || !StringUtils.hasText(passcode)) {
            return new IdxMfaAnswerResult.WrongPasscode(null);
        }
        String idxBase = OktaIdxConstants.HTTPS_PREFIX + okta.getDomain() + OktaIdxConstants.IDX_BASE_PATH;
        Duration timeout = okta.getRequestTimeout().plusSeconds(2);
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put(OktaIdxConstants.JSON_STATE_HANDLE, stateHandle);
            body.put(OktaIdxConstants.JSON_CREDENTIALS, Map.of(OktaIdxConstants.JSON_PASSCODE, passcode));
            IonHttpJson ion = postIonJson(idxBase + OktaIdxConstants.CHALLENGE_ANSWER_PATH, body, timeout);
            if (ion.httpStatus() == HttpStatus.TOO_MANY_REQUESTS.value()) {
                return new IdxMfaAnswerResult.MfaLockedOut();
            }
            if (ion.body() == null) {
                log.warn("Okta IDX MFA answer empty body with HTTP {}", ion.httpStatus());
                return new IdxMfaAnswerResult.AuthServiceFailure();
            }
            return parseAnswerResponse(ion.body());
        } catch (AuthServiceUnavailableException e) {
            throw e;
        } catch (Exception e) {
            log.error("Okta IDX MFA answer failed", e);
            throw new AuthServiceUnavailableException(e);
        }
    }

    public OktaTokenBundle exchangeInteractionCode(String interactionCode, String codeVerifier) {
        return exchangeInteractionCode(interactionCode, codeVerifier, null);
    }

    public OktaTokenBundle exchangeInteractionCode(String interactionCode, String codeVerifier, String tokenEndpointUrl) {
        var okta = oktaProperties;
        if (!StringUtils.hasText(okta.getDomain()) || !StringUtils.hasText(okta.getClientId())
                || !StringUtils.hasText(okta.getClientSecret())) {
            log.warn("Okta token exchange skipped: missing domain, client id, or client secret");
            throw new AuthServiceUnavailableException();
        }
        if (!StringUtils.hasText(interactionCode) || !StringUtils.hasText(codeVerifier)) {
            throw new AuthServiceUnavailableException();
        }
        String issuerBase = OktaIdxConstants.HTTPS_PREFIX + okta.getDomain() + OktaIdxConstants.OAUTH2_PATH_PREFIX
                + okta.getAuthorizationServerId();
        String tokenUrl = StringUtils.hasText(tokenEndpointUrl)
                ? tokenEndpointUrl.trim()
                : issuerBase + "/v1/token";
        Duration timeout = okta.getRequestTimeout().plusSeconds(2);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "interaction_code");
        form.add("interaction_code", interactionCode);
        form.add("client_id", okta.getClientId());
        form.add("client_secret", okta.getClientSecret());
        form.add("code_verifier", codeVerifier);
        try {
            JsonNode tokenJson = postOAuthTokenForm(tokenUrl, form, timeout);
            String access = textOrNull(tokenJson, "access_token");
            String idToken = textOrNull(tokenJson, "id_token");
            if (!StringUtils.hasText(access) || !StringUtils.hasText(idToken)) {
                log.warn("Okta token response missing access_token or id_token");
                throw new AuthServiceUnavailableException();
            }
            String tokenType = textOrNull(tokenJson, "token_type");
            if (!StringUtils.hasText(tokenType)) {
                tokenType = "Bearer";
            }
            long expiresIn = tokenJson.path("expires_in").asLong(3600L);
            return new OktaTokenBundle(access, idToken, tokenType, expiresIn);
        } catch (AuthServiceUnavailableException e) {
            throw e;
        } catch (Exception e) {
            log.error("Okta token exchange failed", e);
            throw new AuthServiceUnavailableException(e);
        }
    }

    private JsonNode postOAuthTokenForm(String url, MultiValueMap<String, String> form, Duration timeout) throws Exception {
        try {
            return oktaWebClient.post()
                    .uri(url)
                    .accept(MediaType.APPLICATION_JSON)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .bodyValue(form)
                    .retrieve()
                    .bodyToMono(JsonNode.class)
                    .block(timeout);
        } catch (WebClientResponseException e) {
            int status = e.getStatusCode().value();
            String rawBody = e.getResponseBodyAsString();
            logOktaNonOkResponse(url, status, rawBody, parseBody(rawBody));
            throw new AuthServiceUnavailableException(e);
        }
    }

    private IdxMfaAnswerResult parseAnswerResponse(JsonNode root) {
        if (root == null) {
            log.warn("Okta IDX MFA answer JSON body was null before parse");
            return new IdxMfaAnswerResult.AuthServiceFailure();
        }
        String stateHandleAfter = textOrNull(root, OktaIdxConstants.JSON_STATE_HANDLE);

        InteractionExchange exchange = extractInteractionExchange(root);
        if (exchange != null && StringUtils.hasText(exchange.interactionCode())) {
            return new IdxMfaAnswerResult.Success(
                    exchange.interactionCode(), stateHandleAfter, exchange.tokenEndpointUrl());
        }

        if (isSessionExpiredResponse(root)) {
            return new IdxMfaAnswerResult.SessionExpired();
        }
        if (isMfaLockedOut(root)) {
            return new IdxMfaAnswerResult.MfaLockedOut();
        }

        if (hasErrorMessages(root)) {
            return new IdxMfaAnswerResult.WrongPasscode(stateHandleAfter);
        }

        if (hasChallengeAuthenticatorRemediation(root)) {
            return new IdxMfaAnswerResult.WrongPasscode(stateHandleAfter);
        }

        log.warn(
                "Okta IDX MFA answer response had no interaction code and no classified errors; idxResponseJson={}",
                idxResponseJsonForLog(root));
        return new IdxMfaAnswerResult.AuthServiceFailure();
    }

    private String idxResponseJsonForLog(JsonNode root) {
        if (root == null || root.isNull()) {
            return "null";
        }
        try {
            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            return root.toString();
        }
    }

    /** Logs full Okta payload at WARN when HTTP status is not 200. */
    private void logOktaNonOkResponse(String url, int httpStatus, String rawBody, JsonNode parsedBody) {
        if (httpStatus == HttpStatus.OK.value()) {
            return;
        }
        log.warn("Okta HTTP {} {} response={}", httpStatus, url, resolveOktaResponseForLog(rawBody, parsedBody));
    }

    private void logChallengeIssueOnHttpOk(int httpStatus, String url, JsonNode root, IdxChallengeResult result) {
        if (httpStatus != HttpStatus.OK.value()) {
            return;
        }
        if (!(result instanceof IdxChallengeResult.DeliveryFailed
                || result instanceof IdxChallengeResult.DeliveryRateLimited)) {
            return;
        }
        String classification =
                result instanceof IdxChallengeResult.DeliveryRateLimited ? "DeliveryRateLimited" : "DeliveryFailed";
        log.warn(
                "Okta HTTP 200 {} classified={} response={}",
                url,
                classification,
                root == null ? "null" : idxResponseJsonForLog(root));
    }

    private String resolveOktaResponseForLog(String rawBody, JsonNode parsedBody) {
        if (StringUtils.hasText(rawBody)) {
            return rawBody.trim();
        }
        if (parsedBody != null && !parsedBody.isNull()) {
            return idxResponseJsonForLog(parsedBody);
        }
        return "(empty)";
    }

    private boolean hasChallengeAuthenticatorRemediation(JsonNode root) {
        JsonNode remediation = root.path(OktaIdxConstants.JSON_REMEDIATION).path(OktaIdxConstants.JSON_VALUE);
        if (!remediation.isArray()) {
            return false;
        }
        for (JsonNode step : remediation) {
            if (OktaIdxConstants.REMEDIATION_CHALLENGE_AUTHENTICATOR.equals(step.path(OktaIdxConstants.JSON_NAME).asText())) {
                return true;
            }
        }
        return false;
    }

    private record InteractionExchange(String interactionCode, String tokenEndpointUrl) {}

    private InteractionExchange extractInteractionExchange(JsonNode root) {
        if (root == null || root.isNull()) {
            return null;
        }
        JsonNode topSwic = root.path(OktaIdxConstants.REMEDIATION_SUCCESS_WITH_INTERACTION_CODE);
        if (topSwic.isObject()) {
            String href = textOrNull(topSwic, "href");
            String code = extractInteractionCodeFromSwicValueArray(topSwic.path(OktaIdxConstants.JSON_VALUE));
            if (StringUtils.hasText(code)) {
                return new InteractionExchange(code, href);
            }
        }
        JsonNode remediation = root.path(OktaIdxConstants.JSON_REMEDIATION).path(OktaIdxConstants.JSON_VALUE);
        if (!remediation.isArray()) {
            return null;
        }
        for (JsonNode step : remediation) {
            if (!OktaIdxConstants.REMEDIATION_SUCCESS_WITH_INTERACTION_CODE.equals(
                    step.path(OktaIdxConstants.JSON_NAME).asText())) {
                continue;
            }
            String href = textOrNull(step, "href");
            String code = extractInteractionCodeFromSwicValueArray(step.path(OktaIdxConstants.JSON_VALUE));
            if (StringUtils.hasText(code)) {
                return new InteractionExchange(code, href);
            }
        }
        return null;
    }

    private String extractInteractionCodeFromSwicValueArray(JsonNode fields) {
        if (!fields.isArray()) {
            return null;
        }
        for (JsonNode field : fields) {
            String fieldName = field.path(OktaIdxConstants.JSON_NAME).asText("");
            if ("interaction_code".equals(fieldName) || "interactionCode".equals(fieldName)) {
                String code = field.path(OktaIdxConstants.JSON_VALUE).asText("");
                return StringUtils.hasText(code) ? code : null;
            }
        }
        return null;
    }

    private boolean isDeliveryRateLimited(JsonNode root) {
        JsonNode values = root.path(OktaIdxConstants.JSON_MESSAGES).path(OktaIdxConstants.JSON_VALUE);
        if (!values.isArray()) {
            return false;
        }
        for (JsonNode m : values) {
            String key = m.path(OktaIdxConstants.JSON_I18N).path(OktaIdxConstants.JSON_KEY).asText("").toLowerCase();
            String text = m.path(OktaIdxConstants.JSON_MESSAGE).asText("").toLowerCase();
            // Okta IDX resend throttle (e.g. HTTP 429 body): oie.tooManyRequests
            if (key.contains("toomanyrequests") || key.contains("too_many_requests")) {
                return true;
            }
            // Email resend cooldown: errors.E0000118
            if (key.contains("e0000118")) {
                return true;
            }
            // SMS resend cooldown: errors.E0000109 or sms.message_sent_recently
            if (key.contains("e0000109") || key.contains("message_sent_recently")) {
                return true;
            }
            if (text.contains("too many") && (text.contains("request") || text.contains("attempt"))) {
                return true;
            }
            if (text.contains("recently sent") || (text.contains("wait") && text.contains("second"))) {
                return true;
            }
        }
        return false;
    }

    private boolean isMfaLockedOut(JsonNode root) {
        if (isDeliveryRateLimited(root)) {
            return true;
        }
        JsonNode values = root.path(OktaIdxConstants.JSON_MESSAGES).path(OktaIdxConstants.JSON_VALUE);
        if (!values.isArray()) {
            return false;
        }
        for (JsonNode m : values) {
            String key = m.path(OktaIdxConstants.JSON_I18N).path(OktaIdxConstants.JSON_KEY).asText("").toLowerCase();
            String text = m.path(OktaIdxConstants.JSON_MESSAGE).asText("").toLowerCase();
            if (key.contains("lock") || text.contains("too many") || text.contains("exceeded")) {
                return true;
            }
            if (text.contains("locked") && (text.contains("factor") || text.contains("authenticator") || text.contains("attempt"))) {
                return true;
            }
        }
        return false;
    }

    private JsonNode postInteractForm(String url, MultiValueMap<String, String> form, Duration timeout) throws Exception {
        try {
            return oktaWebClient.post()
                    .uri(url)
                    .accept(MediaType.APPLICATION_JSON)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .bodyValue(form)
                    .retrieve()
                    .bodyToMono(JsonNode.class)
                    .block(timeout);
        } catch (WebClientResponseException e) {
            int status = e.getStatusCode().value();
            String rawBody = e.getResponseBodyAsString();
            JsonNode err = parseBody(rawBody);
            logOktaNonOkResponse(url, status, rawBody, err);
            if (e.getStatusCode().is5xxServerError()) {
                throw new AuthServiceUnavailableException(e);
            }
            if (err != null && hasErrorMessages(err)) {
                return err;
            }
            throw new AuthServiceUnavailableException(e);
        }
    }

    private JsonNode postJson(String url, Object body, Duration timeout) throws Exception {
        try {
            return oktaWebClient.post()
                    .uri(url)
                    .header(HttpHeaders.ACCEPT, OktaIdxConstants.ION_JSON_MEDIA_TYPE)
                    .header(HttpHeaders.CONTENT_TYPE, OktaIdxConstants.ION_JSON_MEDIA_TYPE)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(JsonNode.class)
                    .block(timeout);
        } catch (WebClientResponseException e) {
            int status = e.getStatusCode().value();
            String rawBody = e.getResponseBodyAsString();
            JsonNode err = parseBody(rawBody);
            logOktaNonOkResponse(url, status, rawBody, err);
            if (e.getStatusCode().is5xxServerError()) {
                throw new AuthServiceUnavailableException(e);
            }
            if (err != null && hasErrorMessages(err)) {
                return err;
            }
            throw new AuthServiceUnavailableException(e);
        }
    }

    private JsonNode parseBody(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            return objectMapper.readTree(raw);
        } catch (Exception e) {
            return null;
        }
    }

    private IdxLoginResult parseIdentifyResponse(JsonNode root, String codeVerifier) {
        if (root == null) {
            return new IdxLoginResult.Failure(IdxLoginResult.FailureKind.AUTH_SERVICE_ERROR);
        }

        if (hasUnlockAccountRemediation(root)) {
            return new IdxLoginResult.Failure(IdxLoginResult.FailureKind.INVALID_CREDENTIALS);
        }

        FailureFromMessages failure = classifyMessages(root);
        if (failure != null) {
            return new IdxLoginResult.Failure(failure.kind());
        }

        JsonNode remediation = root.path(OktaIdxConstants.JSON_REMEDIATION).path(OktaIdxConstants.JSON_VALUE);
        if (remediation.isArray()) {
            for (JsonNode step : remediation) {
                String name = step.path(OktaIdxConstants.JSON_NAME).asText();
                if (OktaIdxConstants.REMEDIATION_SELECT_AUTHENTICATOR_AUTHENTICATE.equals(name)) {
                    String newState = textOrNull(root, OktaIdxConstants.JSON_STATE_HANDLE);
                    if (!StringUtils.hasText(newState)) {
                        return new IdxLoginResult.Failure(IdxLoginResult.FailureKind.AUTH_SERVICE_ERROR);
                    }
                    List<MfaOptionBinding> options = parseMfaOptionBindings(step, root);
                    if (options.isEmpty()) {
                        log.warn("Okta returned select-authenticator-authenticate with no usable options");
                        return new IdxLoginResult.Failure(IdxLoginResult.FailureKind.AUTH_SERVICE_ERROR);
                    }
                    return new IdxLoginResult.MfaRequired(newState, codeVerifier, options);
                }
                if (OktaIdxConstants.REMEDIATION_SUCCESS_WITH_INTERACTION_CODE.equals(name)) {
                    log.info("Okta IDX identify returned successWithInteractionCode; MFA bypass and token exchange are not supported in this flow");
                    return new IdxLoginResult.Failure(IdxLoginResult.FailureKind.AUTH_SERVICE_ERROR);
                }
            }
        }

        log.warn("Okta IDX identify response has no supported remediation after credential verification");
        return new IdxLoginResult.Failure(IdxLoginResult.FailureKind.AUTH_SERVICE_ERROR);
    }

    private static boolean hasUnlockAccountRemediation(JsonNode root) {
        JsonNode remediation = root.path(OktaIdxConstants.JSON_REMEDIATION).path(OktaIdxConstants.JSON_VALUE);
        if (!remediation.isArray()) {
            return false;
        }
        for (JsonNode step : remediation) {
            if (OktaIdxConstants.REMEDIATION_UNLOCK_ACCOUNT.equals(step.path(OktaIdxConstants.JSON_NAME).asText())) {
                return true;
            }
        }
        return false;
    }

    private record FailureFromMessages(IdxLoginResult.FailureKind kind) {}

    private FailureFromMessages classifyMessages(JsonNode root) {
        JsonNode values = root.path(OktaIdxConstants.JSON_MESSAGES).path(OktaIdxConstants.JSON_VALUE);
        if (!values.isArray()) {
            return null;
        }
        boolean anyError = false;
        for (JsonNode m : values) {
            String text = m.path(OktaIdxConstants.JSON_MESSAGE).asText("");
            String i18nKey = m.path(OktaIdxConstants.JSON_I18N).path(OktaIdxConstants.JSON_KEY).asText("");
            if (messageSuggestsInvalidCredentials(text, i18nKey) || containsAuthFailureTextSignal(m)) {
                return new FailureFromMessages(IdxLoginResult.FailureKind.INVALID_CREDENTIALS);
            }
            if (OktaIdxConstants.MESSAGE_CLASS_ERROR.equalsIgnoreCase(m.path(OktaIdxConstants.JSON_CLASS).asText())) {
                anyError = true;
            }
        }
        if (containsAuthFailureTextSignal(root)) {
            return new FailureFromMessages(IdxLoginResult.FailureKind.INVALID_CREDENTIALS);
        }
        if (anyError) {
            return new FailureFromMessages(IdxLoginResult.FailureKind.INVALID_CREDENTIALS);
        }
        return null;
    }

    private static boolean containsAuthFailureTextSignal(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return false;
        }
        if (node.isTextual()) {
            String value = node.asText("");
            return valueHintSuggestsInvalidCredentials(value) || i18nKeySuggestsAuthFailure(value);
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                if (containsAuthFailureTextSignal(child)) {
                    return true;
                }
            }
            return false;
        }
        if (!node.isObject()) {
            return false;
        }
        var fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            if (containsAuthFailureTextSignal(field.getValue())) {
                return true;
            }
        }
        return false;
    }

    private static boolean messageSuggestsInvalidCredentials(String text, String i18nKey) {
        return valueHintSuggestsInvalidCredentials(text) || i18nKeySuggestsAuthFailure(i18nKey);
    }

    private static boolean valueHintSuggestsInvalidCredentials(String value) {
        if (!StringUtils.hasText(value)) {
            return false;
        }
        String lower = value.toLowerCase();
        return lower.contains("locked")
                || lower.contains("lockout")
                || lower.contains("locked out");
    }

    private static boolean i18nKeySuggestsAuthFailure(String value) {
        if (!StringUtils.hasText(value)) {
            return false;
        }
        return value.contains(OktaIdxConstants.IDX_I18N_KEY_AUTH_FAILURE);
    }

    private boolean hasErrorMessages(JsonNode root) {
        JsonNode values = root.path(OktaIdxConstants.JSON_MESSAGES).path(OktaIdxConstants.JSON_VALUE);
        if (!values.isArray()) {
            return false;
        }
        for (JsonNode m : values) {
            if (OktaIdxConstants.MESSAGE_CLASS_ERROR.equalsIgnoreCase(m.path(OktaIdxConstants.JSON_CLASS).asText())) {
                return true;
            }
        }
        return false;
    }

    private List<MfaOptionBinding> parseMfaOptionBindings(JsonNode remediationStep, JsonNode root) {
        List<MfaOptionBinding> out = new ArrayList<>();
        JsonNode enrollments = root.path(OktaIdxConstants.JSON_AUTHENTICATOR_ENROLLMENTS).path(OktaIdxConstants.JSON_VALUE);

        for (JsonNode field : remediationStep.path(OktaIdxConstants.JSON_VALUE)) {
            if (!OktaIdxConstants.FIELD_AUTHENTICATOR.equals(field.path(OktaIdxConstants.JSON_NAME).asText())) {
                continue;
            }
            JsonNode opts = field.path(OktaIdxConstants.JSON_OPTIONS);
            if (!opts.isArray()) {
                continue;
            }
            for (JsonNode opt : opts) {
                String label = opt.path(OktaIdxConstants.JSON_LABEL).asText("");
                String key = primitiveKeyFromOption(opt);
                String hint = hintForAuthenticator(key, opt, enrollments);
                String type = resolveAuthenticatorType(opt, enrollments, key, label);
                Map<String, Object> authBody = buildChallengeAuthenticatorBody(opt, enrollments);
                if (authBody.isEmpty()) {
                    log.warn("Skipping MFA option with empty challenge authenticator (type={})", type);
                    continue;
                }
                out.add(new MfaOptionBinding(
                        type,
                        ticketMfaLabel(type, label, key),
                        hint,
                        authBody));
            }
        }
        return out;
    }

    private Map<String, Object> buildChallengeAuthenticatorBody(JsonNode opt, JsonNode enrollments) {
        Map<String, Object> auth = new LinkedHashMap<>();
        JsonNode relatesObj = firstRelatesTo(opt);
        if (!relatesObj.isMissingNode() && relatesObj.isObject()) {
            JsonNode val = relatesObj.path(OktaIdxConstants.JSON_VALUE);
            String id = textOrNull(val, "id");
            if (StringUtils.hasText(id)) {
                auth.put("id", id);
            }
            String enrType = val.path(OktaIdxConstants.JSON_TYPE).asText("");
            if (StringUtils.hasText(enrType)) {
                auth.put("methodType", mapMethodTypeForChallenge(normalizeOktaAuthenticatorType(enrType)));
            }
        }
        int idx = indexFromRelatesTo(relatesToJsonPointer(opt));
        if (idx >= 0 && enrollments != null && enrollments.isArray() && idx < enrollments.size()) {
            JsonNode enr = enrollments.get(idx);
            if (!auth.containsKey("id")) {
                String id = textOrNull(enr, "id");
                if (StringUtils.hasText(id)) {
                    auth.put("id", id);
                }
            }
            String enrType = enr.path(OktaIdxConstants.JSON_TYPE).asText("");
            if (!auth.containsKey("methodType") && StringUtils.hasText(enrType)) {
                auth.put("methodType", mapMethodTypeForChallenge(normalizeOktaAuthenticatorType(enrType)));
            }
        }
        String mtOpt = extractMethodTypeFromOption(opt);
        if (StringUtils.hasText(mtOpt)) {
            auth.put("methodType", mapMethodTypeForChallenge(normalizeOktaAuthenticatorType(mtOpt)));
        }
        if (!auth.containsKey("id")) {
            String pk = primitiveKeyFromOption(opt);
            if (StringUtils.hasText(pk) && pk.length() > 8 && !"sms".equalsIgnoreCase(pk) && !"email".equalsIgnoreCase(pk)) {
                auth.put("id", pk);
            }
        }
        applyAuthenticatorFormOverrides(opt, auth);
        return auth;
    }

    /**
     * Applies Ion form fields ({@code id}, {@code enrollmentId}). Same as {@code EDG-11_client_login}:
     * always apply catalog {@code id} from the form when present (email options have no {@code enrollmentId} field).
     */
    private static void applyAuthenticatorFormOverrides(JsonNode opt, Map<String, Object> auth) {
        JsonNode formValues =
                opt.path(OktaIdxConstants.JSON_VALUE).path(OktaIdxConstants.JSON_FORM).path(OktaIdxConstants.JSON_VALUE);
        if (!formValues.isArray()) {
            return;
        }
        for (JsonNode field : formValues) {
            String name = field.path(OktaIdxConstants.JSON_NAME).asText("");
            if ("id".equals(name)) {
                String v = field.path(OktaIdxConstants.JSON_VALUE).asText("");
                if (StringUtils.hasText(v)) {
                    auth.put("id", v);
                }
            } else if ("enrollmentId".equals(name)) {
                String v = field.path(OktaIdxConstants.JSON_VALUE).asText("");
                if (StringUtils.hasText(v)) {
                    auth.put("enrollmentId", v);
                }
            }
        }
    }

    private static String mapMethodTypeForChallenge(String normalizedType) {
        if (!StringUtils.hasText(normalizedType) || "unknown".equals(normalizedType)) {
            return "sms";
        }
        return switch (normalizedType) {
            case "email" -> "email";
            case "sms", "voice" -> "sms";
            default -> normalizedType;
        };
    }

    /**
     * POST for IDX challenge flows; returns HTTP status so MFA answer can map Okta 429 to {@link IdxMfaAnswerResult.MfaLockedOut}.
     */
    private record IonHttpJson(JsonNode body, int httpStatus) {}

    private IonHttpJson postIonJson(String url, Object body, Duration timeout) throws Exception {
        try {
            JsonNode node = oktaWebClient.post()
                    .uri(url)
                    .header(HttpHeaders.ACCEPT, OktaIdxConstants.ION_JSON_MEDIA_TYPE)
                    .header(HttpHeaders.CONTENT_TYPE, OktaIdxConstants.ION_JSON_MEDIA_TYPE)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(JsonNode.class)
                    .block(timeout);
            return new IonHttpJson(node, HttpStatus.OK.value());
        } catch (WebClientResponseException e) {
            int status = e.getStatusCode().value();
            String rawBody = e.getResponseBodyAsString();
            JsonNode err = parseBody(rawBody);
            logOktaNonOkResponse(url, status, rawBody, err);
            if (err != null) {
                return new IonHttpJson(err, status);
            }
            if (status == HttpStatus.TOO_MANY_REQUESTS.value()) {
                return new IonHttpJson(null, status);
            }
            throw new AuthServiceUnavailableException(e);
        }
    }

    private IdxChallengeResult executeChallengeRequest(
            String url, Object body, Duration timeout, MfaOptionBinding binding) throws Exception {
        IonHttpJson ion = postIonJson(url, body, timeout);
        if (ion.httpStatus() == HttpStatus.TOO_MANY_REQUESTS.value()) {
            if (ion.body() != null) {
                IdxChallengeResult parsed = parseChallengeResponse(ion.body(), binding, ion.httpStatus(), url);
                if (parsed instanceof IdxChallengeResult.DeliveryRateLimited) {
                    return parsed;
                }
            }
            return new IdxChallengeResult.DeliveryRateLimited(null);
        }
        if (ion.body() == null) {
            log.warn("Okta challenge HTTP {} with empty body for {}", ion.httpStatus(), url);
            throw new AuthServiceUnavailableException();
        }
        return parseChallengeResponse(ion.body(), binding, ion.httpStatus(), url);
    }

    private IdxChallengeResult parseChallengeResponse(
            JsonNode root, MfaOptionBinding binding, int httpStatus, String url) {
        if (root == null) {
            IdxChallengeResult result = new IdxChallengeResult.DeliveryFailed();
            logChallengeIssueOnHttpOk(httpStatus, url, root, result);
            return result;
        }
        if (isSessionExpiredResponse(root)) {
            return new IdxChallengeResult.SessionExpired();
        }
        if (isDeliveryRateLimited(root)) {
            IdxChallengeResult result = new IdxChallengeResult.DeliveryRateLimited(extractDeliveryRateLimitMessage(root));
            logChallengeIssueOnHttpOk(httpStatus, url, root, result);
            return result;
        }
        if (hasErrorMessages(root)) {
            IdxChallengeResult result = new IdxChallengeResult.DeliveryFailed();
            logChallengeIssueOnHttpOk(httpStatus, url, root, result);
            return result;
        }
        String newState = textOrNull(root, OktaIdxConstants.JSON_STATE_HANDLE);
        if (!StringUtils.hasText(newState)) {
            IdxChallengeResult result = new IdxChallengeResult.DeliveryFailed();
            logChallengeIssueOnHttpOk(httpStatus, url, root, result);
            return result;
        }
        String message = extractUserMessageFromChallenge(root, binding);
        return new IdxChallengeResult.Success(newState, message);
    }

    private boolean isSessionExpiredResponse(JsonNode root) {
        JsonNode values = root.path(OktaIdxConstants.JSON_MESSAGES).path(OktaIdxConstants.JSON_VALUE);
        if (!values.isArray()) {
            return false;
        }
        for (JsonNode m : values) {
            String key = m.path(OktaIdxConstants.JSON_I18N).path(OktaIdxConstants.JSON_KEY).asText("");
            String k = key.toLowerCase();
            if (k.contains("idx.session.expired") || k.contains("e0000047") || k.contains("e0000079")) {
                return true;
            }
            String text = m.path(OktaIdxConstants.JSON_MESSAGE).asText("").toLowerCase();
            if (text.contains("session") && (text.contains("expired") || text.contains("invalid"))) {
                return true;
            }
        }
        return false;
    }

    private String extractDeliveryRateLimitMessage(JsonNode root) {
        JsonNode values = root.path(OktaIdxConstants.JSON_MESSAGES).path(OktaIdxConstants.JSON_VALUE);
        if (!values.isArray()) {
            return null;
        }
        for (JsonNode m : values) {
            if (OktaIdxConstants.MESSAGE_CLASS_ERROR.equalsIgnoreCase(m.path(OktaIdxConstants.JSON_CLASS).asText())) {
                String msg = m.path(OktaIdxConstants.JSON_MESSAGE).asText("");
                if (StringUtils.hasText(msg)) {
                    return msg;
                }
            }
        }
        return null;
    }

    private String extractUserMessageFromChallenge(JsonNode root, MfaOptionBinding binding) {
        JsonNode values = root.path(OktaIdxConstants.JSON_MESSAGES).path(OktaIdxConstants.JSON_VALUE);
        if (values.isArray()) {
            for (JsonNode m : values) {
                if ("INFO".equalsIgnoreCase(m.path(OktaIdxConstants.JSON_CLASS).asText())) {
                    String msg = m.path(OktaIdxConstants.JSON_MESSAGE).asText("");
                    if (StringUtils.hasText(msg)) {
                        return msg;
                    }
                }
            }
        }
        if (binding != null) {
            String hint = binding.hint();
            if (StringUtils.hasText(hint)) {
                return "Verification code sent to " + hint + ".";
            }
        }
        return "Verification code sent.";
    }

    private String hintForAuthenticator(String key, JsonNode option, JsonNode enrollments) {
        int idx = indexFromRelatesTo(relatesToJsonPointer(option));
        if (idx >= 0 && enrollments.isArray() && idx < enrollments.size()) {
            JsonNode profile = enrollments.get(idx).path(OktaIdxConstants.JSON_PROFILE);
            String email = textOrNull(profile, OktaIdxConstants.JSON_EMAIL);
            if (StringUtils.hasText(email)) {
                return email;
            }
            String phone = textOrNull(profile, OktaIdxConstants.JSON_PHONE_NUMBER);
            if (!StringUtils.hasText(phone)) {
                phone = textOrNull(profile, OktaIdxConstants.JSON_PHONE);
            }
            if (StringUtils.hasText(phone)) {
                return phone;
            }
        }
        return "";
    }

    private static int indexFromRelatesTo(String relatesTo) {
        if (!StringUtils.hasText(relatesTo)) {
            return -1;
        }
        int open = relatesTo.lastIndexOf('[');
        int close = relatesTo.lastIndexOf(']');
        if (open < 0 || close < open) {
            return -1;
        }
        try {
            return Integer.parseInt(relatesTo.substring(open + 1, close));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * Ion often puts {@code relatesTo} next to {@code label}; some IDX steps nest it under {@code value}.
     */
    private static JsonNode firstRelatesTo(JsonNode opt) {
        JsonNode top = opt.path(OktaIdxConstants.JSON_RELATES_TO);
        if (!top.isMissingNode() && !top.isNull()) {
            return top;
        }
        return opt.path(OktaIdxConstants.JSON_VALUE).path(OktaIdxConstants.JSON_RELATES_TO);
    }

    private static String relatesToJsonPointer(JsonNode opt) {
        JsonNode rel = firstRelatesTo(opt);
        if (rel.isTextual()) {
            return rel.asText("");
        }
        return "";
    }

    private static String primitiveKeyFromOption(JsonNode opt) {
        JsonNode value = opt.get(OktaIdxConstants.JSON_VALUE);
        if (value != null && value.isTextual()) {
            return value.asText();
        }
        JsonNode keyNode = opt.get(OktaIdxConstants.JSON_KEY);
        if (keyNode != null && keyNode.isTextual()) {
            return keyNode.asText();
        }
        return "";
    }

    private static String resolveAuthenticatorType(JsonNode opt, JsonNode enrollments, String key, String label) {
        JsonNode relatesToNode = firstRelatesTo(opt);
        if (!relatesToNode.isMissingNode() && relatesToNode.isObject()) {
            String t = relatesToNode.path(OktaIdxConstants.JSON_VALUE).path(OktaIdxConstants.JSON_TYPE).asText("");
            if (StringUtils.hasText(t)) {
                return normalizeOktaAuthenticatorType(t);
            }
        }
        int idx = indexFromRelatesTo(relatesToJsonPointer(opt));
        if (idx >= 0 && enrollments.isArray() && idx < enrollments.size()) {
            String t = enrollments.get(idx).path(OktaIdxConstants.JSON_TYPE).asText("");
            if (StringUtils.hasText(t)) {
                return normalizeOktaAuthenticatorType(t);
            }
        }
        String methodType = extractMethodTypeFromOption(opt);
        if (StringUtils.hasText(methodType)) {
            return normalizeOktaAuthenticatorType(methodType);
        }
        if (StringUtils.hasText(key)) {
            String fromKey = normalizeOktaAuthenticatorType(key);
            if (!"unknown".equals(fromKey)) {
                return fromKey;
            }
        }
        return mapAuthenticatorFromLabel(label);
    }

    private static String extractMethodTypeFromOption(JsonNode opt) {
        JsonNode formValues = opt.path(OktaIdxConstants.JSON_VALUE).path(OktaIdxConstants.JSON_FORM).path(OktaIdxConstants.JSON_VALUE);
        if (!formValues.isArray()) {
            return "";
        }
        for (JsonNode field : formValues) {
            if (!OktaIdxConstants.FIELD_METHOD_TYPE.equals(field.path(OktaIdxConstants.JSON_NAME).asText())) {
                continue;
            }
            String val = field.path(OktaIdxConstants.JSON_VALUE).asText("");
            if (StringUtils.hasText(val)) {
                return val;
            }
            JsonNode options = field.get(OktaIdxConstants.JSON_OPTIONS);
            if (options != null && options.isArray() && !options.isEmpty()) {
                String first = options.get(0).path(OktaIdxConstants.JSON_VALUE).asText("");
                if (StringUtils.hasText(first)) {
                    return first;
                }
            }
        }
        return "";
    }

    private static String normalizeOktaAuthenticatorType(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "unknown";
        }
        String k = raw.toLowerCase();
        if (k.contains("email")) {
            return "email";
        }
        if (k.contains("sms")) {
            return "sms";
        }
        if (k.contains("voice")) {
            return "voice";
        }
        if (k.contains("phone")) {
            return "sms";
        }
        if (k.contains("totp") || k.contains("otp") || k.contains("google")) {
            return "totp";
        }
        if (k.contains("webauthn") || k.contains("security_key") || k.contains("fido")) {
            return "webauthn";
        }
        if (k.contains("question")) {
            return "security_question";
        }
        return raw;
    }

    private static String ticketMfaLabel(String type, String oktaLabel, String key) {
        if ("email".equals(type)) {
            return "Email";
        }
        if ("sms".equals(type)) {
            return "Phone (SMS)";
        }
        if ("voice".equals(type)) {
            return "Phone (Voice)";
        }
        return StringUtils.hasText(oktaLabel) ? oktaLabel : key;
    }

    private static String mapAuthenticatorFromLabel(String label) {
        if (!StringUtils.hasText(label)) {
            return "unknown";
        }
        String k = label.toLowerCase();
        if (k.contains("email")) {
            return "email";
        }
        if (k.contains("sms")) {
            return "sms";
        }
        if (k.contains("voice")) {
            return "voice";
        }
        if (k.contains("phone")) {
            return "sms";
        }
        if (k.contains("google") || k.contains("authenticator")) {
            return "totp";
        }
        return "unknown";
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String t = node.get(field).asText();
        return StringUtils.hasText(t) ? t : null;
    }

    private static String newPkceVerifier() {
        byte[] bytes = randomBytes(48);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] randomBytes(int len) {
        byte[] b = new byte[len];
        SECURE_RANDOM.nextBytes(b);
        return b;
    }

    private static String pkceChallengeS256(String verifier) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
