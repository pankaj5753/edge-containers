package com.snnsportmed.edgeapp.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.snnsportmed.edgeapp.constants.JwtAuthenticationConstants;
import java.io.IOException;

@Slf4j
@Component
@Order(1)
public class RequestLoggingFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        long startTime = System.currentTimeMillis();

        try {
            filterChain.doFilter(request, response);
        } finally {
            long duration = System.currentTimeMillis() - startTime;
            String method = request.getMethod();
            String uri = request.getRequestURI();
            int status = response.getStatus();
            if (isHealthRequest(uri)) {
                log.trace("{} {} - Status: {} - Duration: {}ms", method, uri, status, duration);
            } else {
                log.info("{} {} - Status: {} - Duration: {}ms", method, uri, status, duration);
            }
        }
    }

    private static boolean isHealthRequest(String uri) {
        if (uri == null) {
            return false;
        }
        return JwtAuthenticationConstants.PERMIT_ALL_HEALTH_PATHS_SKIP_AUDIT.contains(uri)
                || uri.startsWith("/actuator/health/");
    }
}
