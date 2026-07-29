package com.snnsportmed.edgeapp.security;

import com.snnsportmed.edgeapp.constants.JwtAuthenticationConstants;
import com.snnsportmed.edgeapp.service.JwtAuthenticationAuditService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SkipAllPathsLoggingFilterTest {

    @Mock
    private JwtAuthenticationAuditService jwtAuthenticationAuditService;

    @Mock
    private FilterChain filterChain;

    private SkipAllPathsLoggingFilter filter;

    @BeforeEach
    void setUp() {
        filter =
                new SkipAllPathsLoggingFilter(
                        jwtAuthenticationAuditService, JwtAuthenticationConstants.PERMIT_ALL_PATH_PATTERNS);
    }

    @Test
    void doFilter_matchingPermitAllPath_auditsSkippedAndContinuesChain()
            throws ServletException, IOException {
        MockHttpServletRequest request = requestWithPath("/api/auth/login");
        request.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        verify(jwtAuthenticationAuditService).logPermittedPathSkipped(request);
        verify(filterChain).doFilter(eq(request), eq(response));
    }

    @Test
    void doFilter_refreshPath_auditsSkippedAndContinuesChain()
            throws ServletException, IOException {
        MockHttpServletRequest request = requestWithPath("/api/auth/refresh");
        request.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        verify(jwtAuthenticationAuditService).logPermittedPathSkipped(request);
        verify(filterChain).doFilter(eq(request), eq(response));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"/api/health", "/actuator/health"})
    void doFilter_matchingHealthPermitAllPath_doesNotPersistSkippedPathAudit(String path)
            throws ServletException, IOException {
        MockHttpServletRequest request = requestWithPath(path);
        request.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        verify(jwtAuthenticationAuditService, never()).logPermittedPathSkipped(any());
        verify(filterChain).doFilter(eq(request), eq(response));
    }

    @Test
    void doFilter_matchingMfaWildcard_auditsSkipped() throws ServletException, IOException {
        MockHttpServletRequest request = requestWithPath("/api/auth/mfa/verify");
        request.setRemoteAddr("10.0.0.2");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        verify(jwtAuthenticationAuditService).logPermittedPathSkipped(request);
        verify(filterChain).doFilter(any(HttpServletRequest.class), any(HttpServletResponse.class));
    }

    @Test
    void doFilter_nonMatchingPath_doesNotAudit() throws ServletException, IOException {
        MockHttpServletRequest request = requestWithPath("/api/protected/data");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        verify(jwtAuthenticationAuditService, never()).logPermittedPathSkipped(any());
        verify(filterChain).doFilter(request, response);
    }
    
    /**
     * {@link AntPathRequestMatcher} resolves the path from servlet mapping; set servlet path and URI so matching
     * behaves like a dispatcher-mapped request.
     */
    private static MockHttpServletRequest requestWithPath(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setContextPath("");
        request.setServletPath(path);
        request.setRequestURI(path);
        return request;
    }
}
