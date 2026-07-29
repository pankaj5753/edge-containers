package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;
import com.snnsportmed.edgeapp.exception.S3DownloadException;
import com.snnsportmed.edgeapp.exception.S3DownloadValidationException;
import com.snnsportmed.edgeapp.service.ProxyCallAuditService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.net.ssl.SSLSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("S3DownloadServiceImpl")
class S3DownloadServiceImplTest {

    @Mock
    private HttpClient httpClient;

    @Mock
    private ProxyCallAuditService proxyCallAuditService;

    private ProxyPropertiesConfig proxyProperties;
    private S3DownloadServiceImpl service;

    @BeforeEach
    void setUp() {
        proxyProperties = new ProxyPropertiesConfig();
        ProxyPropertiesConfig.DownloadsConfig downloads = new ProxyPropertiesConfig.DownloadsConfig();
        downloads.setTimeoutSeconds(30);
        downloads.setAllowedDomains(List.of("allowed.example.com"));
        downloads.setAllowedExtensions(List.of(".pdf", ".zip"));
        proxyProperties.setDownloads(downloads);
        service = new S3DownloadServiceImpl(proxyProperties, httpClient, proxyCallAuditService);
        lenient().doNothing().when(proxyCallAuditService).logInitiated(any(), any(), any(), any(), any(), any());
        lenient().doNothing().when(proxyCallAuditService).logSuccess(any(), any(), any(), any(), any(), any(), anyInt());
        lenient().doNothing().when(proxyCallAuditService).logFailed(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("null url -> BAD_REQUEST S3_MISSING_URL")
    void nullUrl() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        assertThatThrownBy(() -> service.downloadAndStream(null, req))
                .isInstanceOf(S3DownloadException.class)
                .satisfies(ex -> assertS3((S3DownloadException) ex, "S3_MISSING_URL"));
    }

    @Test
    @DisplayName("blank url -> BAD_REQUEST S3_MISSING_URL")
    void blankUrl() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        assertThatThrownBy(() -> service.downloadAndStream("  ", req))
                .isInstanceOf(S3DownloadException.class)
                .satisfies(ex -> assertS3((S3DownloadException) ex, "S3_MISSING_URL"));
    }

    @Test
    @DisplayName("http scheme -> BAD_REQUEST S3_HTTPS_REQUIRED")
    void httpSchemeRejected() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        assertThatThrownBy(() -> service.downloadAndStream("http://allowed.example.com/a.pdf", req))
                .isInstanceOf(S3DownloadException.class)
                .satisfies(ex -> assertS3((S3DownloadException) ex, "S3_HTTPS_REQUIRED"));
    }

    @Test
    @DisplayName("https URL with empty host -> BAD_REQUEST S3_INVALID_URL_HOST")
    void emptyHostAfterHttps() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        assertThatThrownBy(() -> service.downloadAndStream("https:///folder/file.pdf", req))
                .isInstanceOf(S3DownloadException.class)
                .satisfies(ex -> assertS3((S3DownloadException) ex, "S3_INVALID_URL_HOST"));
    }

    @Test
    @DisplayName("malformed url -> BAD_REQUEST S3_INVALID_PRESIGNED_URL")
    void malformedUri() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        assertThatThrownBy(() -> service.downloadAndStream("https://[bad", req))
                .isInstanceOf(S3DownloadException.class)
                .satisfies(ex -> assertS3((S3DownloadException) ex, "S3_INVALID_PRESIGNED_URL"));
    }

    @Test
    @DisplayName("host not in allowlist -> FORBIDDEN S3_DOMAIN_NOT_ALLOWED")
    void domainNotAllowed() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        assertThatThrownBy(() -> service.downloadAndStream("https://other.example.com/file.pdf", req))
                .isInstanceOf(S3DownloadValidationException.class)
                .satisfies(ex -> assertS3Validation((S3DownloadValidationException) ex, HttpStatus.FORBIDDEN, "S3_DOMAIN_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("extension not allowlisted -> BAD_REQUEST S3_UNSUPPORTED_EXTENSION")
    void extensionNotAllowed() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        assertThatThrownBy(() -> service.downloadAndStream("https://allowed.example.com/file.exe", req))
                .isInstanceOf(S3DownloadValidationException.class)
                .satisfies(ex -> assertS3Validation((S3DownloadValidationException) ex, HttpStatus.BAD_REQUEST, "S3_UNSUPPORTED_EXTENSION"));
    }

    @Test
    @DisplayName("case-insensitive extension match on path")
    void extensionCaseInsensitive() throws Exception {
        HttpServletRequest req = mock(HttpServletRequest.class);
        stubSuccessResponse(200, new ByteArrayInputStream("ok".getBytes(StandardCharsets.UTF_8)));

        ResponseEntity<?> entity = service.downloadAndStream("https://allowed.example.com/file.PDF", req);

        assertThat(entity.getStatusCode().value()).isEqualTo(200);
        assertThat(readBodyAsUtf8(entity)).isEqualTo("ok");
    }

    @ParameterizedTest(name = "allowed extension {0}")
    @CsvSource({".html", ".log"})
    @DisplayName("newly allowlisted extensions pass validation")
    void allowlistedHtmlAndLogExtensions(String extension) throws Exception {
        proxyProperties.getDownloads().setAllowedExtensions(List.of(extension));
        HttpServletRequest req = mock(HttpServletRequest.class);
        stubSuccessResponse(200, new ByteArrayInputStream("ok".getBytes(StandardCharsets.UTF_8)));

        ResponseEntity<?> entity =
                service.downloadAndStream("https://allowed.example.com/file" + extension, req);

        assertThat(entity.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("403 with expired message -> GONE")
    void expiredPresignedUrlReturnsGone() throws Exception {
        HttpServletRequest req = mock(HttpServletRequest.class);
        byte[] xml = "<Error><Code>ExpiredToken</Code></Error>".getBytes(StandardCharsets.UTF_8);
        stubSuccessResponse(403, new ByteArrayInputStream(xml));

        ResponseEntity<?> entity = service.downloadAndStream("https://allowed.example.com/a.pdf", req);

        assertThat(entity.getStatusCode()).isEqualTo(HttpStatus.GONE);
    }

    @Test
    @DisplayName("400 error without expiry markers returns error body and status")
    void upstream400WithoutExpiry() throws Exception {
        HttpServletRequest req = mock(HttpServletRequest.class);
        byte[] body = "plain error".getBytes(StandardCharsets.UTF_8);
        stubSuccessResponse(400, new ByteArrayInputStream(body));

        ResponseEntity<?> entity = service.downloadAndStream("https://allowed.example.com/a.pdf", req);

        assertThat(entity.getStatusCode().value()).isEqualTo(400);
        assertThat(entity.getBody()).isEqualTo(body);
    }

    @Test
    @DisplayName("null extension allowlist skips extension check on any host when domains null")
    void nullAllowedExtensionsSkipsExtensionCheck() throws Exception {
        proxyProperties.getDownloads().setAllowedDomains(null);
        proxyProperties.getDownloads().setAllowedExtensions(null);
        HttpServletRequest req = mock(HttpServletRequest.class);
        stubSuccessResponse(200, new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8)));

        ResponseEntity<?> entity = service.downloadAndStream("https://any.example.org/a.exe", req);

        assertThat(entity.getStatusCode().value()).isEqualTo(200);
    }

    @ParameterizedTest(name = "allowlist={0}, url={1}")
    @CsvSource({
            "allowed.example.com, https://ALLOWED.EXAMPLE.COM/a.pdf",
            "ALLOWED.EXAMPLE.COM, https://allowed.example.com/a.pdf"
    })
    @DisplayName("domain allowlist match is case-insensitive (URL host and config entries)")
    void domainMatchingIsCaseInsensitive(String allowlistDomain, String url) throws Exception {
        proxyProperties.getDownloads().setAllowedDomains(List.of(allowlistDomain));
        HttpServletRequest req = mock(HttpServletRequest.class);
        stubSuccessResponse(200, new ByteArrayInputStream("ok".getBytes(StandardCharsets.UTF_8)));

        ResponseEntity<?> entity = service.downloadAndStream(url, req);

        assertThat(entity.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("null domain allowlist skips domain check and still validates extension")
    void nullAllowedDomainsSkipsHostCheck() throws Exception {
        proxyProperties.getDownloads().setAllowedDomains(null);
        HttpServletRequest req = mock(HttpServletRequest.class);
        stubSuccessResponse(200, new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8)));

        ResponseEntity<?> entity = service.downloadAndStream("https://any-host.example.net/f.zip", req);

        assertThat(entity.getStatusCode().value()).isEqualTo(200);
        assertThat(readBodyAsUtf8(entity)).isEqualTo("x");
    }

    @Test
    @DisplayName("send failure -> BAD_GATEWAY S3_FETCH_FAILED")
    void clientSendFails() throws Exception {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(httpClient.send(
                        any(HttpRequest.class),
                        ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any()))
                .thenThrow(new java.io.IOException("boom"));

        assertThatThrownBy(() -> service.downloadAndStream("https://allowed.example.com/a.pdf", req))
                .isInstanceOf(S3DownloadException.class)
                .satisfies(ex -> {
                    S3DownloadException e = (S3DownloadException) ex;
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(e.getErrorCode()).isEqualTo("S3_FETCH_FAILED");
                    assertThat(e.getCause()).isInstanceOf(java.io.IOException.class);
                });
    }

    private static void assertS3(S3DownloadException ex, String expectedCode) {
        assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(ex.getErrorCode()).isEqualTo(expectedCode);
    }

    private static void assertS3Validation(S3DownloadValidationException ex, HttpStatus expectedStatus, String expectedCode) {
        assertThat(ex.getStatus()).isEqualTo(expectedStatus);
        assertThat(ex.getErrorCode()).isEqualTo(expectedCode);
    }

    private static String readBodyAsUtf8(ResponseEntity<?> entity) throws Exception {
        if (!(entity.getBody() instanceof InputStreamResource resource)) {
            assertThat(entity.getBody()).isInstanceOf(InputStreamResource.class);
            throw new AssertionError("unreachable");
        }
        try (InputStream bodyStream = resource.getInputStream()) {
            return new String(bodyStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static HttpResponse<InputStream> inputStreamResponse(int statusCode, InputStream body) {
        HttpHeaders headers =
                HttpHeaders.of(Map.of("Content-Type", List.of("application/pdf")), (name, value) -> true);
        return new HttpResponse<>() {
            @Override
            public int statusCode() {
                return statusCode;
            }

            @Override
            public HttpRequest request() {
                return HttpRequest.newBuilder().uri(URI.create("https://allowed.example.com/a.pdf")).GET().build();
            }

            @Override
            public Optional<HttpResponse<InputStream>> previousResponse() {
                return Optional.empty();
            }

            @Override
            public HttpHeaders headers() {
                return headers;
            }

            @Override
            public InputStream body() {
                return body;
            }

            @Override
            public Optional<SSLSession> sslSession() {
                return Optional.empty();
            }

            @Override
            public URI uri() {
                return URI.create("https://allowed.example.com/a.pdf");
            }

            @Override
            public HttpClient.Version version() {
                return HttpClient.Version.HTTP_1_1;
            }
        };
    }

    private void stubSuccessResponse(int status, ByteArrayInputStream bodyStream) throws Exception {
        when(httpClient.send(
                        any(HttpRequest.class),
                        ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any()))
                .thenReturn(inputStreamResponse(status, bodyStream));
    }
}
