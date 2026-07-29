package com.snnsportmed.edgeapp.security;

import com.snnsportmed.edgeapp.constants.JwtAuthenticationConstants;
import com.snnsportmed.edgeapp.service.JwtAuthenticationAuditService;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class JWTAuthenticationFailureHandlerTest {

    @Mock
    private JwtAuthenticationAuditService jwtAuthenticationAuditService;

    private JWTAuthenticationFailureHandler handler;

    @BeforeEach
    void setUp() {
        handler = new JWTAuthenticationFailureHandler(jwtAuthenticationAuditService);
    }

    @Test
    void commence_insufficientAuthentication_auditsAuthTokenMissing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        request.setRequestURI("/secure");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.commence(request, response, new InsufficientAuthenticationException("no bearer"));

        verifyAudit(request, "AUTH_TOKEN_MISSING", null);
        assertUnauthorizedJson(response, "AUTH_TOKEN_MISSING");
    }

    @Test
    void commence_insufficientAuthentication_withBearerToken_auditsUsernameFromPayload() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        request.setRequestURI("/secure");
        request.addHeader(
                "Authorization", "Bearer " + minimalJwt("{\"preferred_username\":\"jdoe\",\"sub\":\"oid\"}"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.commence(request, response, new InsufficientAuthenticationException("no bearer"));

        verify(jwtAuthenticationAuditService)
                .logBearerValidationFailed(same(request), eq("AUTH_TOKEN_MISSING"), eq("jdoe"));
        assertUnauthorizedJson(response, "AUTH_TOKEN_MISSING");
    }

    @Test
    void commence_badJwtExpired_auditsAuthTokenExpired() throws Exception {
        MockHttpServletRequest request = request("/api/x", "1.1.1.1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AuthenticationException ex =
                new OAuth2AuthenticationException(
                        new OAuth2Error("invalid_token"), new BadJwtException("Jwt expired at ..."));

        handler.commence(request, response, ex);

        verifyAudit(request, "AUTH_TOKEN_EXPIRED", null);
        assertUnauthorizedJson(response, "AUTH_TOKEN_EXPIRED");
    }

    @Test
    void commence_badJwtIssClaim_auditsIssuerMismatch() throws Exception {
        MockHttpServletRequest request = request("/r", "2.2.2.2");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AuthenticationException ex =
                new OAuth2AuthenticationException(
                        new OAuth2Error("invalid_token"),
                        new BadJwtException("The iss claim is not equal to the configured issuer"));

        handler.commence(request, response, ex);

        verifyAudit(request, "AUTH_TOKEN_ISSUER_MISMATCH", null);
        assertUnauthorizedJson(response, "AUTH_TOKEN_ISSUER_MISMATCH");
    }

    @Test
    void commence_badJwtIssuerKeyword_auditsIssuerMismatch() throws Exception {
        MockHttpServletRequest request = request("/r", "3.3.3.3");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AuthenticationException ex =
                new OAuth2AuthenticationException(
                        new OAuth2Error("invalid_token"),
                        new BadJwtException("invalid issuer value"));

        handler.commence(request, response, ex);

        verifyAudit(request, "AUTH_TOKEN_ISSUER_MISMATCH", null);
        assertUnauthorizedJson(response, "AUTH_TOKEN_ISSUER_MISMATCH");
    }

    @Test
    void commence_badJwtNestedExpiredMessage_auditsAuthTokenExpired() throws Exception {
        MockHttpServletRequest request = request("/r", "4.4.4.4");
        MockHttpServletResponse response = new MockHttpServletResponse();

        BadJwtException badJwt = new BadJwtException("decode failed");
        badJwt.initCause(new RuntimeException("token Expired yesterday"));
        AuthenticationException ex =
                new OAuth2AuthenticationException(new OAuth2Error("invalid_token"), badJwt);

        handler.commence(request, response, ex);

        verifyAudit(request, "AUTH_TOKEN_EXPIRED", null);
        assertUnauthorizedJson(response, "AUTH_TOKEN_EXPIRED");
    }

    @Test
    void commence_badJwtUnknown_auditsAuthTokenInvalid() throws Exception {
        MockHttpServletRequest request = request("/r", "5.5.5.5");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AuthenticationException ex =
                new OAuth2AuthenticationException(
                        new OAuth2Error("invalid_token"), new BadJwtException("malformed"));

        handler.commence(request, response, ex);

        verifyAudit(request, "AUTH_TOKEN_INVALID", null);
        assertUnauthorizedJson(response, "AUTH_TOKEN_INVALID");
    }

    @Test
    void commence_badJwtNestedInCauseChain_isFound() throws Exception {
        MockHttpServletRequest request = request("/r", "6.6.6.6");
        MockHttpServletResponse response = new MockHttpServletResponse();

        BadJwtException inner = new BadJwtException("expired");
        RuntimeException middle = new RuntimeException("wrap", inner);
        AuthenticationException ex =
                new OAuth2AuthenticationException(new OAuth2Error("invalid_token"), middle);

        handler.commence(request, response, ex);

        verifyAudit(request, "AUTH_TOKEN_EXPIRED", null);
        assertUnauthorizedJson(response, "AUTH_TOKEN_EXPIRED");
    }

    @Test
    void commence_genericAuthenticationException_auditsAuthenticationFailed() throws Exception {
        MockHttpServletRequest request = request("/r", "7.7.7.7");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AuthenticationException ex =
                new AuthenticationException("other") {
                    private static final long serialVersionUID = 1L;
                };

        handler.commence(request, response, ex);

        verifyAudit(request, "AUTHENTICATION_FAILED", null);
        assertUnauthorizedJson(response, "AUTHENTICATION_FAILED");
    }

    private static MockHttpServletRequest request(String uri, String remoteAddr) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(uri);
        request.setRemoteAddr(remoteAddr);
        return request;
    }

    private void verifyAudit(HttpServletRequest request, String expectedReason, String expectedUsername) {
        verify(jwtAuthenticationAuditService)
                .logBearerValidationFailed(
                        same(request),
                        eq(expectedReason),
                        expectedUsername == null ? isNull() : eq(expectedUsername));
    }

    private static String minimalJwt(String payloadJson) {
        String header =
                Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        String payload =
                Base64.getUrlEncoder().withoutPadding().encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        return header + "." + payload + ".sig";
    }

    private static void assertUnauthorizedJson(MockHttpServletResponse response, String errorCode)
            throws Exception {
        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(response.getContentType()).contains(MediaType.APPLICATION_JSON_VALUE);
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).contains("\"error_code\": \"" + errorCode + "\"");
        assertThat(body).contains(JwtAuthenticationConstants.JsonErrorResponse.UNAUTHORIZED_BODY_TEMPLATE.formatted(errorCode));
    }
}
