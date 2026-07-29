package com.snnsportmed.edgeapp.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.snnsportmed.edgeapp.constants.JwtAuthenticationConstants;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Base64;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.StringUtils;

/**
 * Resolves a display username from JWT claims or the Bearer header, reads claims from the security context, and
 * trims {@code username} claim values (IdP prefixes such as {@code Okta_} are preserved).
 */
public final class JwtUsernameExtractor {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private JwtUsernameExtractor() {}

    public static String fromJwt(Jwt jwt) {
        if (jwt == null) {
            return null;
        }
        Optional<String> username = getClaimStringFromJwt(jwt, JwtAuthenticationConstants.JwtClaimName.USERNAME);
        return username.orElseGet(() -> getClaimStringFromJwt(jwt, JwtAuthenticationConstants.JwtClaimName.PREFERRED_USERNAME)
                .or(() -> getClaimStringFromJwt(jwt, JwtAuthenticationConstants.JwtClaimName.EMAIL))
                .or(() -> getClaimStringFromJwt(jwt, JwtClaimNames.SUB))
                .orElse(null));
    }

    public static String fromAuthorizationHeader(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String auth = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (!StringUtils.hasText(auth)) {
            return null;
        }
        auth = auth.trim();
        if (!auth.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }
        String token = auth.substring(7).trim();
        return usernameFromUnverifiedJwtPayload(token);
    }

    /**
     * Returns the raw string form of a claim from the current {@link SecurityContextHolder} JWT, or empty if not
     * authenticated with JWT or claim absent.
     */
    public static Optional<String> getClaimString(String claimName) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwtAuth)) {
            return Optional.empty();
        }

        return getClaimStringFromJwt(jwtAuth.getToken(), claimName);
    }

    public static Optional<String> getClaimStringFromJwt(Jwt jwt, String claimName) {
        if (jwt == null || !StringUtils.hasText(claimName)) {
            return Optional.empty();
        }
        Object value = jwt.getClaim(claimName);
        if (value == null) {
            return Optional.empty();
        }

        String s = String.valueOf(value).trim();
        return StringUtils.hasText(s)
                ? Optional.of(s)
                : Optional.empty();
    }

    public static Optional<String> resolveUsernameFromSecurityContext() {
        return getClaimString(JwtAuthenticationConstants.JwtClaimName.USERNAME);
    }

    static String usernameFromUnverifiedJwtPayload(String token) {
        if (!StringUtils.hasText(token)) {
            return null;
        }
        try {
            String[] parts = token.split("\\.");
            if (parts.length < 2) {
                return null;
            }
            byte[] jsonBytes = Base64.getUrlDecoder().decode(parts[1]);
            JsonNode root = OBJECT_MAPPER.readTree(jsonBytes);
            if (root == null || !root.isObject()) {
                return null;
            }
            for (String key : new String[] {JwtAuthenticationConstants.JwtClaimName.USERNAME,
                    JwtAuthenticationConstants.JwtClaimName.PREFERRED_USERNAME,
                    JwtAuthenticationConstants.JwtClaimName.EMAIL, JwtClaimNames.SUB}) {
                if (!root.hasNonNull(key)) {
                    continue;
                }
                String v = root.get(key).asText();
                if (!StringUtils.hasText(v)) {
                    continue;
                }
                return v.trim();
            }
            return null;
        } catch (IllegalArgumentException | java.io.IOException e) {
            return null;
        }
    }
}
