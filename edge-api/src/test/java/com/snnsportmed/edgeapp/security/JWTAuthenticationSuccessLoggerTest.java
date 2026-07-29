package com.snnsportmed.edgeapp.security;

import com.snnsportmed.edgeapp.service.JwtAuthenticationAuditService;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class JWTAuthenticationSuccessLoggerTest {

    @Mock
    private JwtAuthenticationAuditService jwtAuthenticationAuditService;

    private JWTAuthenticationSuccessLogger logger;

    @BeforeEach
    void setUp() {
        logger = new JWTAuthenticationSuccessLogger(jwtAuthenticationAuditService);
    }

    @AfterEach
    void clearRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void convert_withRequestContext_callsAuditWithIpPathAndSubject() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.168.4.1");
        request.setRequestURI("/api/resource");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        Jwt jwt = testJwt("principal-sub");

        var authentication = logger.convert(jwt);

        assertThat(authentication).isInstanceOf(JwtAuthenticationToken.class);
        verify(jwtAuthenticationAuditService)
                .logBearerValidationSuccess("192.168.4.1", "/api/resource", "principal-sub");
    }

    @Test
    void convert_withoutRequestContext_passesEmptyIpAndPath() {
        Jwt jwt = testJwt("only-subject");

        logger.convert(jwt);

        verify(jwtAuthenticationAuditService).logBearerValidationSuccess("", "", "only-subject");
    }

    private static Jwt testJwt(String subject) {
        Instant issuedAt = Instant.parse("2025-01-01T00:00:00Z");
        Instant expiresAt = issuedAt.plusSeconds(3600);
        Map<String, Object> headers = Map.of("alg", "HS256");
        Map<String, Object> claims = new HashMap<>();
        claims.put("sub", subject);
        claims.put("scope", "openid");
        return new Jwt(
                "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
                issuedAt,
                expiresAt,
                headers,
                claims);
    }
}
