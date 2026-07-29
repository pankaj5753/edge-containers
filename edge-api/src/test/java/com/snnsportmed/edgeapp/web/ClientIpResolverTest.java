package com.snnsportmed.edgeapp.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ClientIpResolverTest {

    @Test
    void normalizeForStorage_mapsIpv6LoopbackToIpv4() {
        assertThat(ClientIpResolver.normalizeForStorage("0:0:0:0:0:0:0:1")).isEqualTo("127.0.0.1");
    }

    @Test
    void normalizeForStorage_truncatesOverlongLiteral() {
        String longIp = "a".repeat(60);
        assertThat(ClientIpResolver.normalizeForStorage(longIp))
                .hasSize(ClientIpResolver.MAX_SOURCE_IP_LENGTH);
    }

    @Test
    void normalizeForStorage_stripsIpv6ZoneId() {
        String normalized = ClientIpResolver.normalizeForStorage("fe80::1%eth12");
        assertThat(normalized).doesNotContain("%");
        assertThat(normalized).startsWith("fe80");
    }
}
