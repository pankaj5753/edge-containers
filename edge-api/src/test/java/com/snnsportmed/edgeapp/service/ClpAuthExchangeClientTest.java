package com.snnsportmed.edgeapp.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.exception.AuthServiceUnavailableException;
import com.snnsportmed.edgeapp.exception.BaseException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ClpAuthExchangeClientTest {

    private final ClpAuthExchangeClient client =
            new ClpAuthExchangeClient(mock(WebClient.Builder.class), new EdgeProperties(), new ObjectMapper());

    @ParameterizedTest
    @ValueSource(ints = {403, 408, 500, 501, 502, 503, 504})
    void mapRefreshFailure_serviceSideStatusesCollapseToAuthServiceUnavailable(int status) {
        WebClientResponseException upstream = WebClientResponseException.create(
                status,
                "upstream error",
                HttpHeaders.EMPTY,
                "{\"message\":\"ignored upstream message\"}".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);

        RuntimeException mapped =
                ReflectionTestUtils.invokeMethod(client, "mapRefreshFailure", upstream, "native_app");

        assertThat(mapped).isInstanceOf(AuthServiceUnavailableException.class);
        AuthServiceUnavailableException ex = (AuthServiceUnavailableException) mapped;
        assertThat(ex.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(ex.getErrorCode()).isEqualTo("AUTH_SERVICE_UNAVAILABLE");
        assertThat(ex.getMessage()).isEqualTo("An error occurred during authentication. Please try again.");
        assertThat(ex.isRetry()).isTrue();
    }

    @Test
    void mapRefreshFailure_unauthorizedStillReturnsTokenExpired() {
        WebClientResponseException upstream = WebClientResponseException.create(
                401,
                "unauthorized",
                HttpHeaders.EMPTY,
                "{\"message\":\"Refresh token is invalid or expired. Please login again.\"}"
                        .getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);

        RuntimeException mapped =
                ReflectionTestUtils.invokeMethod(client, "mapRefreshFailure", upstream, "native_app");

        assertThat(mapped).isInstanceOf(BaseException.class);
        BaseException ex = (BaseException) mapped;
        assertThat(ex.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(ex.getErrorCode()).isEqualTo("TOKEN_EXPIRED");
        assertThat(ex.getMessage()).isEqualTo("Refresh token is invalid or expired. Please login again.");
        assertThat(ex.isRetry()).isFalse();
    }

    @Test
    void mapRefreshFailure_invalidClientStillReturnsBadRequest() {
        WebClientResponseException upstream = WebClientResponseException.create(
                400,
                "bad request",
                HttpHeaders.EMPTY,
                "{\"error_code\":\"INVALID_CLIENT\",\"message\":\"Unknown client_identifier\"}"
                        .getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);

        RuntimeException mapped =
                ReflectionTestUtils.invokeMethod(client, "mapRefreshFailure", upstream, "native_app");

        assertThat(mapped).isInstanceOf(BaseException.class);
        BaseException ex = (BaseException) mapped;
        assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(ex.getErrorCode()).isEqualTo("INVALID_CLIENT");
        assertThat(ex.getMessage()).isEqualTo("Unknown client_identifier: native_app");
        assertThat(ex.isRetry()).isFalse();
    }
}
