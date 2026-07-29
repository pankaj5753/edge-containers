package com.snnsportmed.edgeapp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.snnsportmed.edgeapp.clp.ClpAuthConstants;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.dto.response.MfaVerifySuccessResponse;
import com.snnsportmed.edgeapp.exception.AuthServiceUnavailableException;
import com.snnsportmed.edgeapp.exception.BaseException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeoutException;

@Service
@RequiredArgsConstructor
@Slf4j
public class ClpAuthExchangeClient {

    private final WebClient.Builder webClientBuilder;
    private final EdgeProperties edgeProperties;
    private final ObjectMapper objectMapper;

    public MfaVerifySuccessResponse exchangeOktaIdTokenForCognitoSession(String oktaIdToken) {
        if (!StringUtils.hasText(oktaIdToken)) {
            throw new AuthServiceUnavailableException();
        }
        String clientIdentifier = edgeProperties.getClp().getClientIdentifier();
        if (!StringUtils.hasText(clientIdentifier)) {
            log.warn("CLP auth exchange skipped: edge.clp.client-identifier is not configured");
            throw new AuthServiceUnavailableException();
        }

        String baseUrl = resolveExchangeBaseUrl();
        if (!StringUtils.hasText(baseUrl)) {
            log.warn("CLP auth exchange skipped: set BRIDGE_UNAUTH_BASE_URL (edge.clp.auth-exchange-base-url)");
            throw new AuthServiceUnavailableException();
        }

        URI uri = resolveExchangeUri(baseUrl, ClpAuthConstants.AUTH_EXCHANGE_PATH);
        Duration timeout = resolveExchangeTimeout();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("okta_id_token", oktaIdToken);
        body.put("client_identifier", clientIdentifier.trim());

        WebClient client = webClientBuilder.build();

        try {
            JsonNode root = client.post()
                    .uri(uri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(JsonNode.class)
                    .timeout(timeout)
                    .block();

            return mapResponse(root);
        } catch (WebClientResponseException e) {
            log.warn("CLP auth exchange HTTP {} body={}", e.getStatusCode().value(), e.getResponseBodyAsString());
            throw new AuthServiceUnavailableException(e);
        } catch (AuthServiceUnavailableException e) {
            throw e;
        } catch (Exception e) {
            log.error("CLP auth exchange failed", e);
            throw new AuthServiceUnavailableException(e);
        }
    }

    /**
     * Exchanges a Cognito refresh token for new Cognito tokens via {@link ClpAuthConstants#AUTH_EXCHANGE_PATH}.
     */
    public MfaVerifySuccessResponse exchangeRefreshTokenForCognitoSession(String refreshToken, String clientIdentifier) {
        if (!StringUtils.hasText(refreshToken) || !StringUtils.hasText(clientIdentifier)) {
            throw new IllegalArgumentException("refreshToken and clientIdentifier are required");
        }
        String baseUrl = resolveExchangeBaseUrl();
        if (!StringUtils.hasText(baseUrl)) {
            log.warn("CLP auth exchange skipped: set BRIDGE_UNAUTH_BASE_URL (edge.clp.auth-exchange-base-url)");
            throw new AuthServiceUnavailableException();
        }

        URI uri = resolveExchangeUri(baseUrl, ClpAuthConstants.AUTH_EXCHANGE_PATH);
        Duration timeout = resolveExchangeTimeout();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("refresh_token", refreshToken.trim());
        body.put("client_identifier", clientIdentifier.trim());

        WebClient client = webClientBuilder.build();

        try {
            JsonNode root = client.post()
                    .uri(uri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(JsonNode.class)
                    .timeout(timeout)
                    .block();

            return mapResponse(root);
        } catch (WebClientResponseException e) {
            log.warn("CLP refresh HTTP {} body={}", e.getStatusCode().value(), e.getResponseBodyAsString());
            throw mapRefreshFailure(e, clientIdentifier.trim());
        } catch (WebClientRequestException e) {
            log.warn("CLP refresh network error: {}", e.getMessage());
            throw refreshServiceUnavailable(e);
        } catch (AuthServiceUnavailableException e) {
            throw e;
        } catch (Exception e) {
            if (isLikelyTimeout(e)) {
                throw refreshServiceUnavailable(e);
            }
            log.error("CLP refresh failed", e);
            throw refreshServiceUnavailable(e);
        }
    }

    private static boolean isLikelyTimeout(Throwable e) {
        for (Throwable c = e; c != null; c = c.getCause()) {
            if (c instanceof TimeoutException) {
                return true;
            }
            String m = c.getMessage();
            if (m != null && m.toLowerCase(Locale.ROOT).contains("timeout")) {
                return true;
            }
        }
        return false;
    }

    private RuntimeException mapRefreshFailure(WebClientResponseException e, String clientIdentifier) {
        int status = e.getStatusCode().value();
        String raw = e.getResponseBodyAsString();
        String code = extractJsonField(raw, "error_code");
        if (!StringUtils.hasText(code)) {
            code = extractJsonField(raw, "errorCode");
        }
        String msg = extractJsonMessage(raw);

        return switch (status) {
            case 400 -> mapRefreshBadRequest(code, msg, clientIdentifier);
            case 401 -> new BaseException(
                    "Refresh token is invalid or expired. Please login again.",
                    HttpStatus.UNAUTHORIZED,
                    "TOKEN_EXPIRED",
                    true,
                    false);
            case 403, 408, 500, 502, 503, 504 -> refreshServiceUnavailable(e);
            default -> {
                if (status >= 500) {
                    yield refreshServiceUnavailable(e);
                }
                yield new BaseException(
                        StringUtils.hasText(msg) ? msg : "Token refresh failed.",
                        HttpStatus.valueOf(status),
                        StringUtils.hasText(code) ? code : "AUTH_ERROR",
                        true,
                        false);
            }
        };
    }

    private BaseException mapRefreshBadRequest(String errorCode, String message, String clientIdentifier) {
        if ("INVALID_CLIENT".equalsIgnoreCase(errorCode)) {
            return new BaseException(
                    "Unknown client_identifier: " + clientIdentifier,
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CLIENT",
                    true,
                    false);
        }
        return new BaseException(
                StringUtils.hasText(message) ? message : "Bad request.",
                HttpStatus.BAD_REQUEST,
                StringUtils.hasText(errorCode) ? errorCode : "BAD_REQUEST",
                true,
                false);
    }

    private AuthServiceUnavailableException refreshServiceUnavailable(Throwable cause) {
        return new AuthServiceUnavailableException(
                "An error occurred during authentication. Please try again.",
                cause);
    }

    private String extractJsonField(String json, String field) {
        if (!StringUtils.hasText(json)) {
            return "";
        }
        try {
            JsonNode n = objectMapper.readTree(json);
            return text(n, field);
        } catch (Exception ignored) {
            return "";
        }
    }

    private String extractJsonMessage(String json) {
        if (!StringUtils.hasText(json)) {
            return "";
        }
        try {
            JsonNode n = objectMapper.readTree(json);
            String m = text(n, "message");
            if (StringUtils.hasText(m)) {
                return m;
            }
            return text(n, "Message");
        } catch (Exception ignored) {
            return "";
        }
    }

    private MfaVerifySuccessResponse mapResponse(JsonNode root) {
        if (root == null || root.isNull()) {
            throw new AuthServiceUnavailableException();
        }
        JsonNode payload = root.has("access_token") || root.has("AccessToken") ? root : root.path("data");
        if (!payload.has("access_token") && !payload.has("AccessToken")) {
            JsonNode ar = payload.path("AuthenticationResult");
            if (ar.isMissingNode() || ar.isNull()) {
                ar = payload.path("authentication_result");
            }
            if (!ar.isMissingNode() && !ar.isNull()) {
                payload = ar;
            }
        }

        String access = firstToken(payload, "access_token", "AccessToken");
        String idToken = firstToken(payload, "id_token", "IdToken");
        if (!StringUtils.hasText(access) || !StringUtils.hasText(idToken)) {
            log.warn("CLP auth exchange response missing access/id token keys");
            throw new AuthServiceUnavailableException();
        }
        String tokenType = text(payload, "token_type");
        if (!StringUtils.hasText(tokenType)) {
            tokenType = text(payload, "TokenType");
        }
        if (!StringUtils.hasText(tokenType)) {
            tokenType = "Bearer";
        }
        long expiresIn = payload.path("expires_in").asLong(0);
        if (expiresIn <= 0) {
            expiresIn = payload.path("ExpiresIn").asLong(3600L);
        }
        if (expiresIn <= 0) {
            expiresIn = 3600L;
        }

        String refresh = firstToken(payload, "refresh_token", "RefreshToken");

        return MfaVerifySuccessResponse.builder()
                .status("authenticated")
                .accessToken(access)
                .idToken(idToken)
                .tokenType(tokenType)
                .expiresIn(expiresIn)
                .refreshToken(StringUtils.hasText(refresh) ? refresh : null)
                .build();
    }

    private static String firstToken(JsonNode payload, String snake, String pascal) {
        String a = text(payload, snake);
        if (StringUtils.hasText(a)) {
            return a;
        }
        return text(payload, pascal);
    }

    private static String text(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return "";
        }
        String t = node.get(field).asText("");
        return StringUtils.hasText(t) ? t : "";
    }

    private String resolveExchangeBaseUrl() {
        String url = edgeProperties.getClp().getAuthExchangeBaseUrl();
        return StringUtils.hasText(url) ? url.trim() : "";
    }

    private Duration resolveExchangeTimeout() {
        double sec = edgeProperties.getClp().getAuthExchangeTimeoutSeconds();
        if (!(sec > 0)) {
            throw new IllegalStateException(
                    "CLP_AUTH_EXCHANGE_TIMEOUT_SECONDS must be configured via application.yml");
        }
        long nanos = Math.round(sec * 1_000_000_000L);
        long minNanos = 1_000_000L;
        if (nanos < minNanos) {
            nanos = minNanos;
        }
        return Duration.ofNanos(nanos);
    }

    private URI resolveExchangeUri(String baseUrl, String path) {
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        String p = path.startsWith("/") ? path : "/" + path;
        return URI.create(base + p);
    }
}
