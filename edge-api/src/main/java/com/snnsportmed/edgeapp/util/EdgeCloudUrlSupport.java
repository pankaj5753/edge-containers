package com.snnsportmed.edgeapp.util;

import org.springframework.util.StringUtils;

/** Builds absolute URLs from {@code EDGE_CLOUD_BASE_URL} and API path segments. */
public final class EdgeCloudUrlSupport {

    private EdgeCloudUrlSupport() {}

    public static String joinBaseUrlAndPath(String baseUrl, String path) {
        if (!StringUtils.hasText(baseUrl)) {
            throw new IllegalArgumentException("baseUrl is required");
        }
        if (!StringUtils.hasText(path)) {
            throw new IllegalArgumentException("path is required");
        }
        String base = baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String rel = path.trim();
        if (!rel.startsWith("/")) {
            rel = "/" + rel;
        }
        return base + rel;
    }
}
