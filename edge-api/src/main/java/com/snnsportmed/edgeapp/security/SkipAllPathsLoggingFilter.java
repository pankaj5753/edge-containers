package com.snnsportmed.edgeapp.security;

import com.snnsportmed.edgeapp.constants.JwtAuthenticationConstants;
import com.snnsportmed.edgeapp.service.JwtAuthenticationAuditService;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

/**
 * Logs requests whose path matches {@link com.snnsportmed.edgeapp.constants.JwtAuthenticationConstants#PERMIT_ALL_PATH_PATTERNS}
 * (aligned with permitAll rules in {@link com.snnsportmed.edgeapp.config.SecurityConfig}).
 */
public class SkipAllPathsLoggingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(SkipAllPathsLoggingFilter.class);
    private static final UrlPathHelper URL_PATH_HELPER = new UrlPathHelper();

    private final JwtAuthenticationAuditService jwtAuthenticationAuditService;
    private final List<AntPathRequestMatcher> matchers;

    public SkipAllPathsLoggingFilter(
            JwtAuthenticationAuditService jwtAuthenticationAuditService, List<String> antPatterns) {
        this.jwtAuthenticationAuditService = jwtAuthenticationAuditService;
        this.matchers =
                antPatterns.stream().map(AntPathRequestMatcher::new).collect(Collectors.toList());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        for (AntPathRequestMatcher matcher : matchers) {
            if (matcher.matches(request)) {
                log.trace(
                        JwtAuthenticationConstants.JwtLogFormat.SKIP_JWT_FOR_PERMITTED_PATH,
                        ClientIpResolver.resolve(request),
                        request.getRequestURI(),
                        Instant.now());
                if (!JwtAuthenticationConstants.PERMIT_ALL_HEALTH_PATHS_SKIP_AUDIT.contains(
                        URL_PATH_HELPER.getPathWithinApplication(request))) {
                    jwtAuthenticationAuditService.logPermittedPathSkipped(request);
                }
                break;
            }
        }
        filterChain.doFilter(request, response);
    }
}
