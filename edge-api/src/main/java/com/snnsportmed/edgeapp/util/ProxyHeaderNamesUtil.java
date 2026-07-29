package com.snnsportmed.edgeapp.util;

import java.util.Locale;
import java.util.Set;

/**
 * Hop-by-hop headers that must not be forwarded onto upstream HTTP/1.1 requests or back to the tablet.
 *
 * <p>{@link java.net.http.HttpRequest.Builder#header(String, String)} also rejects a fixed set of
 * <em>restricted</em> names (e.g. {@code Content-Length}); use {@link #isRestrictedForJdkHttpClientRequest(String)}
 * when copying servlet headers onto an outbound {@code HttpRequest}.
 */
public final class ProxyHeaderNamesUtil {

    private static final Set<String> HOP_BY_HOP_HEADERS = Set.of(
            "connection",
            "keep-alive",
            "proxy-authenticate",
            "proxy-authorization",
            "te",
            "trailer",
            "transfer-encoding",
            "upgrade",
            "host"
    );

    /**
     * Header names {@link java.net.http.HttpRequest.Builder} refuses for user-supplied values
     * (same policy as the JDK client implementation).
     */
    private static final Set<String> JDK_HTTP_CLIENT_RESTRICTED_REQUEST_HEADERS = Set.of(
            "connection",
            "content-length",
            "expect",
            "host",
            "upgrade"
    );

    private ProxyHeaderNamesUtil() {
    }

    public static boolean isHopByHop(String headerName) {
        return headerName != null && HOP_BY_HOP_HEADERS.contains(headerName.toLowerCase(Locale.ROOT));
    }

    public static boolean isRestrictedForJdkHttpClientRequest(String headerName) {
        return headerName != null
                && JDK_HTTP_CLIENT_RESTRICTED_REQUEST_HEADERS.contains(headerName.toLowerCase(Locale.ROOT));
    }
}
