package com.snnsportmed.edgeapp.security;

import com.snnsportmed.edgeapp.constants.JwtAuthenticationConstants;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.assertj.core.api.Assertions.assertThat;

class JwtUsernameExtractorTest {

    @Test
    void fromJwt_returnsNullWhenJwtNull() {
        assertThat(JwtUsernameExtractor.fromJwt(null)).isNull();
    }

    @Test
    void fromJwt_prefersUsernameClaim() {
        Jwt jwt =
                jwt(
                        Map.of(
                                JwtAuthenticationConstants.JwtClaimName.USERNAME,
                                "login-name",
                                JwtAuthenticationConstants.JwtClaimName.PREFERRED_USERNAME,
                                "pref",
                                "sub",
                                "oid"));
        assertThat(JwtUsernameExtractor.fromJwt(jwt)).isEqualTo("login-name");
    }

    @Test
    void fromJwt_prefersPreferredUsernameOverEmailAndSub() {
        Jwt jwt =
                jwt(
                        Map.of(
                                JwtAuthenticationConstants.JwtClaimName.PREFERRED_USERNAME,
                                "alice",
                                JwtAuthenticationConstants.JwtClaimName.EMAIL,
                                "a@b.com",
                                "sub",
                                "sub-id"));
        assertThat(JwtUsernameExtractor.fromJwt(jwt)).isEqualTo("alice");
    }

    @Test
    void fromJwt_prefersEmailOverSub() {
        Jwt jwt =
                jwt(
                        Map.of(
                                JwtAuthenticationConstants.JwtClaimName.EMAIL,
                                "bob@example.com",
                                "sub",
                                "sub-only"));
        assertThat(JwtUsernameExtractor.fromJwt(jwt)).isEqualTo("bob@example.com");
    }

    @Test
    void fromJwt_usesSubWhenNoOtherClaims() {
        Jwt jwt = jwt(Map.of("sub", "sub-value"));
        assertThat(JwtUsernameExtractor.fromJwt(jwt)).isEqualTo("sub-value");
    }

    @Test
    void fromJwt_blankSub_returnsNull() {
        Jwt jwt = jwt(Map.of("sub", "   "));
        assertThat(JwtUsernameExtractor.fromJwt(jwt)).isNull();
    }

    @Test
    void fromJwt_usernameClaimNullFallsThroughToSub() {
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtAuthenticationConstants.JwtClaimName.USERNAME, null);
        claims.put("sub", "fallback");
        Jwt jwt = jwt(claims);
        assertThat(JwtUsernameExtractor.fromJwt(jwt)).isEqualTo("fallback");
    }

    @Test
    void fromJwt_usernameOktaPrefixOnly_usesUsernameClaim() {
        Jwt jwt =
                jwt(
                        Map.of(
                                JwtAuthenticationConstants.JwtClaimName.USERNAME,
                                "okta_",
                                JwtAuthenticationConstants.JwtClaimName.PREFERRED_USERNAME,
                                "real-user"));
        assertThat(JwtUsernameExtractor.fromJwt(jwt)).isEqualTo("okta_");
    }

    @Test
    void fromJwt_preservesOktaPrefixOnUsernameClaim() {
        Jwt jwt = jwt(Map.of(JwtAuthenticationConstants.JwtClaimName.USERNAME, "Okta_00u21r1oirbqaN65w1d8"));
        assertThat(JwtUsernameExtractor.fromJwt(jwt)).isEqualTo("Okta_00u21r1oirbqaN65w1d8");
    }

    @Test
    void fromAuthorizationHeader_returnsNullWhenRequestOrHeaderMissing() {
        assertThat(JwtUsernameExtractor.fromAuthorizationHeader(null)).isNull();
        MockHttpServletRequest empty = new MockHttpServletRequest();
        assertThat(JwtUsernameExtractor.fromAuthorizationHeader(empty)).isNull();
    }

    @Test
    void fromAuthorizationHeader_nonBearerScheme_returnsNull() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Basic dGVzdA==");
        assertThat(JwtUsernameExtractor.fromAuthorizationHeader(request)).isNull();
    }

    @Test
    void fromAuthorizationHeader_bearerParsesPayloadCaseInsensitivePrefix() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(
                "Authorization",
                "bearer " + minimalJwt("{\"preferred_username\":\"jdoe\",\"sub\":\"oid\"}"));
        assertThat(JwtUsernameExtractor.fromAuthorizationHeader(request)).isEqualTo("jdoe");
    }

    @Test
    void fromAuthorizationHeader_bearerPrefersUsernameClaimInPayload() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(
                "Authorization",
                "Bearer " + minimalJwt("{\"username\":\"u1\",\"sub\":\"oid\"}"));
        assertThat(JwtUsernameExtractor.fromAuthorizationHeader(request)).isEqualTo("u1");
    }

    @Test
    void fromAuthorizationHeader_preservesOktaPrefixOnUsernameInPayload() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(
                "Authorization",
                "Bearer " + minimalJwt("{\"username\":\"OKTA_abc\",\"sub\":\"oid\"}"));
        assertThat(JwtUsernameExtractor.fromAuthorizationHeader(request)).isEqualTo("OKTA_abc");
    }

    @Test
    void usernameFromUnverifiedJwtPayload_malformed_returnsNull() {
        assertThat(JwtUsernameExtractor.usernameFromUnverifiedJwtPayload(null)).isNull();
        assertThat(JwtUsernameExtractor.usernameFromUnverifiedJwtPayload("")).isNull();
        assertThat(JwtUsernameExtractor.usernameFromUnverifiedJwtPayload("not-a-jwt")).isNull();
        assertThat(JwtUsernameExtractor.usernameFromUnverifiedJwtPayload("onlyone")).isNull();
    }

    @Test
    void usernameFromUnverifiedJwtPayload_invalidBase64_returnsNull() {
        assertThat(JwtUsernameExtractor.usernameFromUnverifiedJwtPayload("a.b!!!.c")).isNull();
    }

    private static Jwt jwt(Map<String, Object> claims) {
        Instant iat = Instant.parse("2025-01-01T00:00:00Z");
        return new Jwt("token", iat, iat.plusSeconds(3600), Map.of("alg", "none"), new HashMap<>(claims));
    }

    private static String minimalJwt(String payloadJson) {
        String header =
                Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        String payload =
                Base64.getUrlEncoder().withoutPadding().encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        return header + "." + payload + ".sig";
    }
}
