package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.client.S3DownloadPresignedUrlClient;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;
import com.snnsportmed.edgeapp.dto.request.DownloadPresignedUrlRequest;
import com.snnsportmed.edgeapp.exception.S3DownloadException;
import com.snnsportmed.edgeapp.exception.S3DownloadValidationException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("DownloadPresignedUrlServiceImpl")
class DownloadPresignedUrlServiceImplTest {

    private static final String PRESIGNED_URL =
            "https://test.example.com/reports/2026/SR-001.pdf?X-Amz-Signature=abc";

    @Mock
    private S3DownloadPresignedUrlClient s3DownloadPresignedUrlClient;

    @Mock
    private HttpServletRequest httpRequest;

    private ProxyPropertiesConfig proxyProperties;
    private EdgeProperties edgeProperties;
    private DownloadPresignedUrlServiceImpl service;

    @BeforeEach
    void setUp() {
        proxyProperties = new ProxyPropertiesConfig();
        ProxyPropertiesConfig.DownloadsConfig downloads = new ProxyPropertiesConfig.DownloadsConfig();
        downloads.setTimeoutSeconds(30);
        downloads.setAllowedDomains(List.of("test.example.com"));
        downloads.setAllowedExtensions(List.of(".pdf", ".zip"));
        downloads.setAllowedBuckets(List.of("test-media-bucket:us-east-1"));
        proxyProperties.setDownloads(downloads);

        edgeProperties = new EdgeProperties();
        edgeProperties.setFacilityId("FAC-TEST");

        service = new DownloadPresignedUrlServiceImpl(proxyProperties, edgeProperties, s3DownloadPresignedUrlClient);
    }

    @Test
    @DisplayName("success -> returns download_url, file_size, content_type, expires_in from Lambda")
    void success() {
        when(s3DownloadPresignedUrlClient.requestDownloadPresignedUrl(any()))
                .thenReturn(
                        com.snnsportmed.edgeapp.dto.response.S3DownloadPresignedUrlResponse.builder()
                                .operationType("download")
                                .presignedUrl(PRESIGNED_URL)
                                .s3Key("reports/2026/SR-001.pdf")
                                .contentType("application/pdf")
                                .fileSizeBytes(2_457_600L)
                                .expiresIn(300)
                                .build());

        var response =
                service.requestPresignedUrl(
                        DownloadPresignedUrlRequest.builder()
                                .bucket("test-media-bucket")
                                .region("us-east-1")
                                .filePath("reports/2026/SR-001.pdf")
                                .build(),
                        httpRequest);

        assertThat(response.getDownloadUrl()).isEqualTo(PRESIGNED_URL);
        assertThat(response.getFileSize()).isEqualTo(2_457_600L);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getExpiresIn()).isEqualTo(300);
    }

    @Test
    @DisplayName("bucket not on allowlist -> BUCKET_NOT_ALLOWED")
    void bucketNotAllowed() {
        assertThatThrownBy(
                        () ->
                                service.requestPresignedUrl(
                                        DownloadPresignedUrlRequest.builder()
                                                .bucket("other-bucket")
                                                .region("us-east-1")
                                                .filePath("reports/a.pdf")
                                                .build(),
                                        httpRequest))
                .isInstanceOf(S3DownloadValidationException.class)
                .satisfies(
                        ex ->
                                assertThat(((S3DownloadValidationException) ex).getErrorCode())
                                        .isEqualTo("BUCKET_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("unsupported extension -> UNSUPPORTED_FILE_TYPE")
    void unsupportedExtension() {
        assertThatThrownBy(
                        () ->
                                service.requestPresignedUrl(
                                        DownloadPresignedUrlRequest.builder()
                                                .bucket("test-media-bucket")
                                                .region("us-east-1")
                                                .filePath("reports/a.exe")
                                                .build(),
                                        httpRequest))
                .isInstanceOf(S3DownloadValidationException.class)
                .satisfies(
                        ex ->
                                assertThat(((S3DownloadValidationException) ex).getErrorCode())
                                        .isEqualTo("UNSUPPORTED_FILE_TYPE"));
    }

    @Test
    @DisplayName("Lambda 404 -> OBJECT_NOT_FOUND")
    void objectNotFound() {
        when(s3DownloadPresignedUrlClient.requestDownloadPresignedUrl(any()))
                .thenThrow(S3DownloadException.objectNotFound("reports/2026/SR-999.pdf"));

        assertThatThrownBy(
                        () ->
                                service.requestPresignedUrl(
                                        DownloadPresignedUrlRequest.builder()
                                                .bucket("test-media-bucket")
                                                .region("us-east-1")
                                                .filePath("reports/2026/SR-999.pdf")
                                                .build(),
                                        httpRequest))
                .isInstanceOf(S3DownloadException.class)
                .satisfies(
                        ex ->
                                assertThat(((S3DownloadException) ex).getErrorCode())
                                        .isEqualTo("OBJECT_NOT_FOUND"));
    }
}
