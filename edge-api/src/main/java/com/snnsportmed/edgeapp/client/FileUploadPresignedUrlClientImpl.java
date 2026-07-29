package com.snnsportmed.edgeapp.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.EdgeCloudApiPaths;
import com.snnsportmed.edgeapp.constants.FileUploadTransferConstants;
import com.snnsportmed.edgeapp.exception.CloudTransferException;
import com.snnsportmed.edgeapp.util.EdgeCloudUrlSupport;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor
public class FileUploadPresignedUrlClientImpl implements FileUploadPresignedUrlClient {

    private static final Logger log = LoggerFactory.getLogger(FileUploadPresignedUrlClientImpl.class);

    private final HttpClient outboundHttpClient;
    private final ObjectMapper objectMapper;
    private final EdgeProperties edgeProperties;

    @Override
    public PresignedUrlResponse requestPresignedUrl(PresignedUrlRequest request) throws CloudTransferException {
        PresignedUrlResponse parsed = postPresignedUrl(request, "presign_init");
        validateInitResponse(parsed);
        return parsed;
    }

    @Override
    public PresignedUrlResponse completeMultipartUpload(PresignedUrlCompleteRequest request)
            throws CloudTransferException {
        PresignedUrlResponse parsed = postPresignedUrl(request, "presign_complete");
        if (parsed == null || !StringUtils.hasText(parsed.s3Key())) {
            throw new CloudTransferException("Presigned URL complete response missing s3_key");
        }
        return parsed;
    }

    private PresignedUrlResponse postPresignedUrl(Object requestBody, String operation) throws CloudTransferException {
        EdgeProperties.FileUploadTransferProperties transfer =
                edgeProperties.getFileUploadProperties().getTransfer();
        String cloudBaseUrl = edgeProperties.getCloud().getBaseUrl();
        if (!StringUtils.hasText(cloudBaseUrl)) {
            throw CloudTransferException.configuration("EDGE_CLOUD_BASE_URL is not configured");
        }
        String presignUrl =
                EdgeCloudUrlSupport.joinBaseUrlAndPath(cloudBaseUrl, EdgeCloudApiPaths.UPLOAD_PRESIGNED_URL);
        String bearer = normalizeBearer(transfer.getFacilityM2mToken());
        if (!StringUtils.hasText(bearer)) {
            throw CloudTransferException.configuration("FACILITY_M2M_TOKEN is not configured");
        }

        byte[] body;
        try {
            body = objectMapper.writeValueAsBytes(requestBody);
        } catch (Exception e) {
            throw new CloudTransferException("Failed to serialize presigned URL request", e);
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
            if (status < 200 || status >= 300) {
                log.warn(
                        "{} {}_failed status={}",
                        FileUploadTransferConstants.LOG_UPLOAD_TRANSFER,
                        operation,
                        status);
                throw CloudTransferException.presignFailed(status, truncate(responseBody));
            }
            return objectMapper.readValue(responseBody, PresignedUrlResponse.class);
        } catch (CloudTransferException e) {
            throw e;
        } catch (Exception e) {
            throw new CloudTransferException("Presigned URL request failed", e);
        }
    }

    private static void validateInitResponse(PresignedUrlResponse parsed) throws CloudTransferException {
        if (parsed == null || !StringUtils.hasText(parsed.uploadType())) {
            throw new CloudTransferException("Presigned URL response missing upload_type");
        }
        String uploadType = parsed.uploadType().trim().toLowerCase(Locale.ROOT);
        if (FileUploadTransferConstants.UPLOAD_TYPE_SINGLE.equals(uploadType)) {
            if (!StringUtils.hasText(parsed.presignedUrl())) {
                throw new CloudTransferException("Presigned URL response missing presigned_url");
            }
            return;
        }
        if (FileUploadTransferConstants.UPLOAD_TYPE_MULTIPART.equals(uploadType)) {
            if (!StringUtils.hasText(parsed.uploadId())) {
                throw new CloudTransferException("Presigned URL multipart response missing upload_id");
            }
            if (parsed.parts() == null || parsed.parts().isEmpty()) {
                throw new CloudTransferException("Presigned URL multipart response missing parts");
            }
            return;
        }
        throw CloudTransferException.unexpectedUploadType(parsed.uploadType());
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
