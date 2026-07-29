package com.snnsportmed.edgeapp.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;

/**
 * Path helpers for {@code /api/proxy/{service}/**} forwarding.
 */
public final class ProxyRequestPathUtil {

    private static final String PROXY_API_PREFIX = "/api/proxy/";

    private ProxyRequestPathUtil() {
    }

    /**
     * Returns the request path after {contextPath}/api/proxy/{service}, or {@code ""} if the URI
     * does not start with that prefix or there is no tail path.
     */
    public static String extractRemainingPathAfterServiceName(HttpServletRequest request, String service) {
        if (request == null || !StringUtils.hasText(service)) {
            return "";
        }

        String requestUri = request.getRequestURI();
        if (requestUri == null) {
            return "";
        }

        String contextPath = request.getContextPath() == null ? "" : request.getContextPath();
        String prefix = contextPath + PROXY_API_PREFIX + service;

        if (!requestUri.startsWith(prefix)) {
            return "";
        }

        String remainingPath = requestUri.substring(prefix.length());

        return remainingPath.isBlank() ? "" : remainingPath;
    }
}
