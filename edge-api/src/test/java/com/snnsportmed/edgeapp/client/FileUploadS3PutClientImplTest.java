package com.snnsportmed.edgeapp.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FileUploadS3PutClientImplTest {

    @Test
    void normalizeEtag_stripsQuotes() {
        assertThat(FileUploadS3PutClientImpl.normalizeEtag("\"abc123\"")).isEqualTo("abc123");
        assertThat(FileUploadS3PutClientImpl.normalizeEtag("abc123")).isEqualTo("abc123");
    }
}
