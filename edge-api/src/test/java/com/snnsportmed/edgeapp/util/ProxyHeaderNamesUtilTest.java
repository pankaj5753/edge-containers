package com.snnsportmed.edgeapp.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ProxyHeaderNamesUtil")
class ProxyHeaderNamesUtilTest {

    @Test
    @DisplayName("hop-by-hop names are detected case-insensitively")
    void hopByHop_caseInsensitive() {
        assertThat(ProxyHeaderNamesUtil.isHopByHop("Connection")).isTrue();
        assertThat(ProxyHeaderNamesUtil.isHopByHop("TRANSFER-ENCODING")).isTrue();
        assertThat(ProxyHeaderNamesUtil.isHopByHop("Host")).isTrue();
    }

    @Test
    @DisplayName("non hop-by-hop header returns false")
    void notHopByHop() {
        assertThat(ProxyHeaderNamesUtil.isHopByHop("Content-Type")).isFalse();
        assertThat(ProxyHeaderNamesUtil.isHopByHop("Authorization")).isFalse();
    }

    @Test
    @DisplayName("null header name is not hop-by-hop")
    void nullName() {
        assertThat(ProxyHeaderNamesUtil.isHopByHop(null)).isFalse();
    }

    @Test
    @DisplayName("JDK HttpClient rejects Content-Length and Expect on HttpRequest.Builder")
    void jdkHttpClientRestricted_caseInsensitive() {
        assertThat(ProxyHeaderNamesUtil.isRestrictedForJdkHttpClientRequest("Content-Length")).isTrue();
        assertThat(ProxyHeaderNamesUtil.isRestrictedForJdkHttpClientRequest("EXPECT")).isTrue();
        assertThat(ProxyHeaderNamesUtil.isRestrictedForJdkHttpClientRequest("Authorization")).isFalse();
        assertThat(ProxyHeaderNamesUtil.isRestrictedForJdkHttpClientRequest(null)).isFalse();
    }
}
