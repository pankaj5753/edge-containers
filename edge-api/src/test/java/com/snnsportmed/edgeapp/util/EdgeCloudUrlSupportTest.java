package com.snnsportmed.edgeapp.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EdgeCloudUrlSupportTest {

    @Test
    void joinBaseUrlAndPath_normalizesTrailingSlash() {
        assertThat(EdgeCloudUrlSupport.joinBaseUrlAndPath(
                        "https://api.example.com/dev1/", "/v1/upload/presigned-url"))
                .isEqualTo("https://api.example.com/dev1/v1/upload/presigned-url");
    }
}
