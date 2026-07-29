package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;
import com.snnsportmed.edgeapp.exception.S3DownloadException;
import com.snnsportmed.edgeapp.exception.S3DownloadValidationException;
import com.snnsportmed.edgeapp.service.ProxyCallAuditService;
import com.snnsportmed.edgeapp.service.S3DownloadService;
import com.snnsportmed.edgeapp.security.JwtUsernameExtractor;
import com.snnsportmed.edgeapp.util.ProxyHeaderNamesUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.core.io.InputStreamResource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class S3DownloadServiceImpl implements S3DownloadService {

    /*
     * Presigned URL query parameters may contain sensitive credentials.
     * Audit logs store "n/a" to avoid DB column length issues.
     */
    private static final String S3_AUDIT_QUERY_PARAMS_NA = "n/a";

    private final ProxyPropertiesConfig proxyProperties;
    private final HttpClient outboundHttpClient;
    private final ProxyCallAuditService proxyCallAuditService;

    @Override
    public ResponseEntity<?> downloadAndStream(String rawUrl, HttpServletRequest incomingRequest) {
        String user = JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse("");
        String correlationId = resolveCorrelationId(incomingRequest);

        URI uri = parseUri(rawUrl, user, correlationId, incomingRequest);
        validateAllowedDomain(uri, user, correlationId, incomingRequest);
        validateAllowedExtension(uri, user, correlationId, incomingRequest);

        String domain = uri.getHost();
        String path = Optional.ofNullable(uri.getPath()).orElse("");

        proxyCallAuditService.logInitiated(incomingRequest, domain, path, S3_AUDIT_QUERY_PARAMS_NA, "GET", user);

        HttpRequest request = HttpRequest.newBuilder(uri)
                .GET()
                .timeout(Duration.ofSeconds(proxyProperties.getDownloads().getTimeoutSeconds()))
                .build();

        try {
            HttpResponse<InputStream> s3Response = outboundHttpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());

            int s3StatusCode = s3Response.statusCode();
            HttpStatusCode statusCode = HttpStatusCode.valueOf(s3StatusCode);
            HttpHeaders responseHeaders = extractSafeResponseHeaders(s3Response);

            if (s3StatusCode >= 400) {
                byte[] errorBody;
                try (InputStream errorStream = s3Response.body()) {
                    errorBody = errorStream.readAllBytes();
                }

                if (isExpiredPresignedUrl(s3StatusCode, errorBody)) {
                    log.info(
                            "download completed: domain={}, path={}, httpmethod=GET, user={}, correlationId={}, status={}",
                            domain, path, user, correlationId, HttpStatus.GONE.value()
                    );
                    proxyCallAuditService.logFailed(
                            incomingRequest,
                            domain,
                            path,
                            S3_AUDIT_QUERY_PARAMS_NA,
                            "GET",
                            user,
                            HttpStatus.GONE.value(),
                            "presigned URL expired"
                    );
                    return ResponseEntity.status(HttpStatus.GONE).build();
                }

                log.info(
                        "download completed: domain={}, path={}, httpmethod=GET, user={}, correlationId={}, status={}",
                        domain, path, user, correlationId, s3StatusCode
                );
                proxyCallAuditService.logFailed(
                        incomingRequest,
                        domain,
                        path,
                        S3_AUDIT_QUERY_PARAMS_NA,
                        "GET",
                        user,
                        s3StatusCode,
                        "S3 returned error status"
                );
                return new ResponseEntity<>(errorBody, responseHeaders, statusCode);
            }

            // Success path: return S3 body as a Resource so Spring uses ResourceHttpMessageConverter (avoids
            // HttpMessageNotWritableException with StreamingResponseBody + preset Content-Type).
            normalizeHeadersForBinaryDownload(responseHeaders);

            InputStream s3Body = s3Response.body();
            AtomicBoolean completionLogged = new AtomicBoolean();
            InputStream bodyForClient = new FilterInputStream(s3Body) {
                @Override
                public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        if (completionLogged.compareAndSet(false, true)) {
                            log.info(
                                    "download stream completed: domain={}, path={}, httpmethod=GET, user={}, correlationId={}, status={}",
                                    domain,
                                    path,
                                    user,
                                    correlationId,
                                    s3StatusCode
                            );
                            proxyCallAuditService.logSuccess(
                                    incomingRequest,
                                    domain,
                                    path,
                                    S3_AUDIT_QUERY_PARAMS_NA,
                                    "GET",
                                    user,
                                    s3StatusCode
                            );
                        }
                    }
                }
            };

            return new ResponseEntity<>(new InputStreamResource(bodyForClient), responseHeaders, statusCode);

        } catch (S3DownloadException ex) {
            throw ex;
        } catch (S3DownloadValidationException ex) {
            throw ex;
        } catch (Exception ex) {
            proxyCallAuditService.logFailed(
                    incomingRequest,
                    domain,
                    path,
                    S3_AUDIT_QUERY_PARAMS_NA,
                    "GET",
                    user,
                    null,
                    "Failed to fetch file from S3"
            );
            throw new S3DownloadException(
                    "Failed to fetch file from S3",
                    HttpStatus.BAD_GATEWAY,
                    "S3_FETCH_FAILED",
                    ex
            );
        }
    }

    private static String resolveCorrelationId(HttpServletRequest incomingRequest) {
        if (incomingRequest == null) {
            return "";
        }
        String id = incomingRequest.getHeader("X-Request-Id");
        if (StringUtils.hasText(id)) {
            return id.trim();
        }
        id = incomingRequest.getHeader("X-Correlation-Id");
        return StringUtils.hasText(id) ? id.trim() : "";
    }

    private URI parseUri(String rawUrl, String user, String correlationId, HttpServletRequest incomingRequest) {
        if (!StringUtils.hasText(rawUrl)) {
            log.info(
                    "download rejected: domain={}, path={}, httpmethod=GET, user={}, correlationId={}, status={}, reason={}",
                    null,
                    null,
                    user,
                    correlationId,
                    HttpStatus.BAD_REQUEST.value(),
                    "missing url parameter"
            );
            proxyCallAuditService.logFailed(
                    incomingRequest,
                    null,
                    null,
                    S3_AUDIT_QUERY_PARAMS_NA,
                    "GET",
                    user,
                    HttpStatus.BAD_REQUEST.value(),
                    "missing url parameter"
            );
            throw new S3DownloadException(
                    "Missing required query parameter: url",
                    HttpStatus.BAD_REQUEST,
                    "S3_MISSING_URL"
            );
        }

        try {
            // Use the value as provided by Spring MVC (already application/x-www-form-urlencoded decoded once).
            URI uri = URI.create(rawUrl.trim());

            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                log.info(
                        "download rejected: domain={}, path={}, httpmethod=GET, user={}, correlationId={}, status={}, reason={}",
                        uri.getHost(),
                        uri.getPath(),
                        user,
                        correlationId,
                        HttpStatus.BAD_REQUEST.value(),
                        "only https presigned URLs are supported"
                );
                proxyCallAuditService.logFailed(
                        incomingRequest,
                        uri.getHost(),
                        uri.getPath(),
                        S3_AUDIT_QUERY_PARAMS_NA,
                        "GET",
                        user,
                        HttpStatus.BAD_REQUEST.value(),
                        "only https presigned URLs are supported"
                );
                throw new S3DownloadException(
                        "Only https presigned URLs are supported",
                        HttpStatus.BAD_REQUEST,
                        "S3_HTTPS_REQUIRED"
                );
            }

            if (!StringUtils.hasText(uri.getHost())) {
                log.info(
                        "download rejected: domain={}, path={}, httpmethod=GET, user={}, correlationId={}, status={}, reason={}",
                        uri.getHost(),
                        uri.getPath(),
                        user,
                        correlationId,
                        HttpStatus.BAD_REQUEST.value(),
                        "invalid presigned URL host"
                );
                proxyCallAuditService.logFailed(
                        incomingRequest,
                        uri.getHost(),
                        uri.getPath(),
                        S3_AUDIT_QUERY_PARAMS_NA,
                        "GET",
                        user,
                        HttpStatus.BAD_REQUEST.value(),
                        "invalid presigned URL host"
                );
                throw new S3DownloadException(
                        "Invalid presigned URL host",
                        HttpStatus.BAD_REQUEST,
                        "S3_INVALID_URL_HOST"
                );
            }

            return uri;
        } catch (IllegalArgumentException ex) {
            log.info(
                    "download rejected: domain={}, path={}, httpmethod=GET, user={}, correlationId={}, status={}, reason={}",
                    null,
                    null,
                    user,
                    correlationId,
                    HttpStatus.BAD_REQUEST.value(),
                    "invalid presigned URL"
            );
            proxyCallAuditService.logFailed(
                    incomingRequest,
                    null,
                    null,
                    S3_AUDIT_QUERY_PARAMS_NA,
                    "GET",
                    user,
                    HttpStatus.BAD_REQUEST.value(),
                    "invalid presigned URL"
            );
            throw new S3DownloadException(
                    "Invalid presigned URL",
                    HttpStatus.BAD_REQUEST,
                    "S3_INVALID_PRESIGNED_URL",
                    ex
            );
        }
    }

    private void validateAllowedDomain(URI uri, String user, String correlationId, HttpServletRequest incomingRequest) {
        String host = uri.getHost().toLowerCase(Locale.ROOT);

        List<String> allowedDomains = proxyProperties.getDownloads().getAllowedDomains();

        if(allowedDomains == null) {
            log.warn("download domain allowlist is not configured; skipping domain validation for host={}", host);
            return;
        }

        boolean domainAllowed = allowedDomains.stream()
                .filter(StringUtils::hasText)
                .map(domain -> domain.toLowerCase(Locale.ROOT))
                .anyMatch(domain -> domain.equals(host));

        if (!domainAllowed) {
            log.info(
                    "download rejected: domain={}, path={}, httpmethod=GET, user={}, correlationId={}, status={}, reason={}",
                    uri.getHost(),
                    uri.getPath(),
                    user,
                    correlationId,
                    HttpStatus.FORBIDDEN.value(),
                    "domain not allowlisted"
            );
            proxyCallAuditService.logFailed(
                    incomingRequest,
                    uri.getHost(),
                    uri.getPath(),
                    S3_AUDIT_QUERY_PARAMS_NA,
                    "GET",
                    user,
                    HttpStatus.FORBIDDEN.value(),
                    "domain not allowlisted"
            );
            throw S3DownloadValidationException.domainNotAllowed();
        }
    }

    private void validateAllowedExtension(URI uri, String user, String correlationId, HttpServletRequest incomingRequest) {
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = Optional.ofNullable(uri.getPath()).orElse("");
        String lowerPath = path.toLowerCase(Locale.ROOT);

        List<String> allowedExtensions = proxyProperties.getDownloads().getAllowedExtensions();

        if(allowedExtensions == null) {
            log.warn("download extension allowlist is not configured; skipping extension validation for host={}", host);
            return;
        }

        boolean supported = allowedExtensions.stream().anyMatch(lowerPath::endsWith);

        if (!supported) {
            log.info(
                    "download rejected: domain={}, path={}, httpmethod=GET, user={}, correlationId={}, status={}, reason={}",
                    uri.getHost(),
                    uri.getPath(),
                    user,
                    correlationId,
                    HttpStatus.BAD_REQUEST.value(),
                    "extension not allowlisted"
            );
            proxyCallAuditService.logFailed(
                    incomingRequest,
                    uri.getHost(),
                    uri.getPath(),
                    S3_AUDIT_QUERY_PARAMS_NA,
                    "GET",
                    user,
                    HttpStatus.BAD_REQUEST.value(),
                    "extension not allowlisted"
            );
            throw S3DownloadValidationException.extensionNotAllowed();
        }
    }

    private boolean isExpiredPresignedUrl(int statusCode, byte[] errorBody) {
        if (statusCode != 400 && statusCode != 403) {
            return false;
        }

        String body = new String(errorBody, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);

        return body.contains("expiredtoken")
                || body.contains("request has expired")
                || body.contains("requestexpired")
                || body.contains("token expired")
                || body.contains("signature has expired")
                || body.contains("requesttimestamp");
    }

    private HttpHeaders extractSafeResponseHeaders(HttpResponse<?> response) {
        HttpHeaders headers = new HttpHeaders();

        response.headers().map().forEach((name, values) -> {
            if (!ProxyHeaderNamesUtil.isHopByHop(name)) {
                for (String value : values) {
                    headers.add(name, value);
                }
            }
        });

        return headers;
    }

    /**
     * S3 may send {@code Content-Length} and {@code Content-Type} (including {@code application/xml}) that
     * interfere with servlet output of a streamed body. Strip length; coerce XML to octet-stream for passthrough.
     */
    private static void normalizeHeadersForBinaryDownload(HttpHeaders headers) {
        headers.remove(HttpHeaders.CONTENT_LENGTH);
        MediaType contentType = headers.getContentType();
        if (contentType == null) {
            return;
        }
        String subtype = contentType.getSubtype().toLowerCase(Locale.ROOT);
        if (subtype.contains("xml")) {
            headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        }
    }
}
