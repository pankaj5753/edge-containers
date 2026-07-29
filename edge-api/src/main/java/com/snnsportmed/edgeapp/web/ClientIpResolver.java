package com.snnsportmed.edgeapp.web;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import org.springframework.util.StringUtils;

/** Resolves client IP from proxy headers or the socket address for audit and logging. */
public final class ClientIpResolver {

    /** Upper bound for {@code local_audit_log.source_ip} (full IPv6 textual form). */
    public static final int MAX_SOURCE_IP_LENGTH = 45;

    private ClientIpResolver() {}

    public static String resolve(HttpServletRequest request) {
        return normalizeForStorage(resolveRaw(request));
    }

    /**
     * Truncates and canonicalizes a resolved IP so it fits {@code local_audit_log.source_ip}.
     * Loopback IPv6 (e.g. {@code 0:0:0:0:0:0:0:1} from Tomcat on Windows) is stored as {@code 127.0.0.1}.
     */
    public static String normalizeForStorage(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String s = raw.trim();
        int zone = s.indexOf('%');
        if (zone > 0) {
            s = s.substring(0, zone);
        }
        if (s.startsWith("[") && s.contains("]")) {
            s = s.substring(1, s.indexOf(']'));
        }
        try {
            InetAddress addr = InetAddress.getByName(s);
            if (addr.isLoopbackAddress()) {
                return "127.0.0.1";
            }
            s = addr.getHostAddress();
        } catch (UnknownHostException ignored) {
            // keep trimmed literal when not parseable (misconfigured proxy headers)
        }
        if (s.length() > MAX_SOURCE_IP_LENGTH) {
            s = s.substring(0, MAX_SOURCE_IP_LENGTH);
        }
        return s.isEmpty() ? null : s;
    }

    private static String resolveRaw(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(xff)) {
            return xff.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (StringUtils.hasText(realIp)) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }
}
