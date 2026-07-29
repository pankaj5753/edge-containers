package com.snnsportmed.edgeapp.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.EdgeCloudApiPaths;
import com.snnsportmed.edgeapp.dto.request.S3DownloadPresignedUrlRequest;
import com.snnsportmed.edgeapp.dto.response.S3DownloadPresignedUrlResponse;
import com.snnsportmed.edgeapp.exception.S3DownloadException;
import com.snnsportmed.edgeapp.util.EdgeCloudUrlSupport;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor
public class S3DownloadPresignedUrlClientImpl implements S3DownloadPresignedUrlClient {

    private static final Logger log = LoggerFactory.getLogger(S3DownloadPresignedUrlClientImpl.class);

    private final HttpClient outboundHttpClient;
    private final ObjectMapper objectMapper;
    private final EdgeProperties edgeProperties;

    @Override
    public S3DownloadPresignedUrlResponse requestDownloadPresignedUrl(S3DownloadPresignedUrlRequest request) {
        EdgeProperties.FileUploadTransferProperties transfer =
                edgeProperties.getFileUploadProperties().getTransfer();
        String cloudBaseUrl = edgeProperties.getCloud().getBaseUrl();
        if (!StringUtils.hasText(cloudBaseUrl)) {
            throw S3DownloadException.presignFailed("EDGE_CLOUD_BASE_URL is not configured");
        }
        String bearer = normalizeBearer(transfer.getFacilityM2mToken());
        if (!StringUtils.hasText(bearer)) {
            throw S3DownloadException.presignFailed("FACILITY_M2M_TOKEN is not configured");
        }
        String presignUrl =
                EdgeCloudUrlSupport.joinBaseUrlAndPath(cloudBaseUrl, EdgeCloudApiPaths.DOWNLOAD_PRESIGNED_URL);

        byte[] body;
        try {
            body = objectMapper.writeValueAsBytes(request);
        } catch (Exception e) {
            throw S3DownloadException.presignFailed("Failed to serialize presigned download request");
        }

        HttpRequest httpRequest =
                HttpRequest.newBuilder(URI.create(presignUrl.trim()))
                        .timeout(Duration.ofSeconds(transfer.getTimeoutSeconds()))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                        .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                        .build();

        try {
            HttpResponse<String> response =
                    outboundHttpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            String responseBody = response.body() == null ? "" : response.body();
            if (status == 404) {
                throw S3DownloadException.objectNotFound(request.getFileKey());
            }
            if (status < 200 || status >= 300) {
                log.warn("S3 download presign failed status={} file_key={}", status, request.getFileKey());
                throw S3DownloadException.presignFailed("HTTP " + status + " " + truncate(responseBody));
            }
            S3DownloadPresignedUrlResponse parsed =
                    objectMapper.readValue(responseBody, S3DownloadPresignedUrlResponse.class);
            if (parsed == null || !StringUtils.hasText(parsed.getPresignedUrl())) {
                throw S3DownloadException.presignFailed("Response missing presigned_url");
            }
            return parsed;
        } catch (S3DownloadException e) {
            throw e;
        } catch (Exception e) {
            log.warn("S3 download presign request failed file_key={}", request.getFileKey(), e);
            throw S3DownloadException.presignFailed(e.getMessage());
        }
    }

    private static String normalizeBearer(String token) {
        if (!StringUtils.hasText(token)) {
            return "";
        }
        String trimmed = token.trim();
        if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return trimmed.substring(7).trim();
        }
        return trimmed;
    }

    private static String truncate(String value) {
        if (value.length() <= 256) {
            return value;
        }
        return value.substring(0, 256);
    }
}
