package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.client.S3DownloadPresignedUrlClient;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;
import com.snnsportmed.edgeapp.dto.request.DownloadPresignedUrlRequest;
import com.snnsportmed.edgeapp.dto.request.S3DownloadPresignedUrlRequest;
import com.snnsportmed.edgeapp.dto.response.DownloadPresignedUrlResponse;
import com.snnsportmed.edgeapp.dto.response.S3DownloadPresignedUrlResponse;
import com.snnsportmed.edgeapp.exception.S3DownloadException;
import com.snnsportmed.edgeapp.exception.S3DownloadValidationException;
import com.snnsportmed.edgeapp.security.JwtUsernameExtractor;
import com.snnsportmed.edgeapp.service.DownloadPresignedUrlService;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
@Slf4j
public class DownloadPresignedUrlServiceImpl implements DownloadPresignedUrlService {

    private final ProxyPropertiesConfig proxyProperties;
    private final EdgeProperties edgeProperties;
    private final S3DownloadPresignedUrlClient s3DownloadPresignedUrlClient;

    @Override
    public DownloadPresignedUrlResponse requestPresignedUrl(
            DownloadPresignedUrlRequest request, HttpServletRequest httpRequest) {
        String bucket = request.getBucket().trim();
        String region = request.getRegion().trim();
        String filePath = request.getFilePath().trim();
        String user = JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse("");

        validateBucketAllowlist(bucket, region);
        validateFileExtension(filePath);

        String facilityId = edgeProperties.getFacilityId();
        if (!StringUtils.hasText(facilityId)) {
            throw S3DownloadException.presignFailed("EDGE_FACILITY_ID is not configured");
        }

        S3DownloadPresignedUrlResponse cloudResponse =
                s3DownloadPresignedUrlClient.requestDownloadPresignedUrl(
                        S3DownloadPresignedUrlRequest.forDownload(
                                bucket, region, facilityId.trim(), filePath));

        URI presignedUri = parsePresignedUrl(cloudResponse.getPresignedUrl());
        validatePresignedUrlDomain(presignedUri);

        long fileSize = requireFileSizeBytes(cloudResponse);
        String contentType = requireContentType(cloudResponse);
        int expiresIn = cloudResponse.getExpiresIn() == null ? 0 : cloudResponse.getExpiresIn();

        log.info(
                "presigned download URL issued: bucket={}, filePath={}, user={}, fileSize={}, expiresIn={}",
                bucket,
                filePath,
                user,
                fileSize,
                expiresIn);

        return DownloadPresignedUrlResponse.builder()
                .downloadUrl(cloudResponse.getPresignedUrl())
                .fileSize(fileSize)
                .contentType(contentType)
                .expiresIn(expiresIn)
                .build();
    }

    private static long requireFileSizeBytes(S3DownloadPresignedUrlResponse response) {
        Long fileSizeBytes = response.getFileSizeBytes();
        if (fileSizeBytes == null || fileSizeBytes < 0) {
            throw S3DownloadException.presignFailed("Lambda response missing file_size_bytes");
        }
        return fileSizeBytes;
    }

    private static String requireContentType(S3DownloadPresignedUrlResponse response) {
        if (!StringUtils.hasText(response.getContentType())) {
            throw S3DownloadException.presignFailed("Lambda response missing content_type");
        }
        return response.getContentType().trim();
    }

    private void validateBucketAllowlist(String bucket, String region) {
        List<String> allowedBuckets = proxyProperties.getDownloads().getAllowedBuckets();
        if (allowedBuckets == null || allowedBuckets.isEmpty()) {
            log.warn("download bucket allowlist is not configured; skipping bucket validation for bucket={}", bucket);
            return;
        }

        String normalizedBucket = bucket.toLowerCase(Locale.ROOT);
        String normalizedRegion = region.toLowerCase(Locale.ROOT);

        boolean allowed =
                allowedBuckets.stream()
                        .filter(StringUtils::hasText)
                        .map(entry -> entry.trim().split(":", 2))
                        .filter(parts -> parts.length == 2)
                        .anyMatch(
                                parts ->
                                        parts[0].trim().toLowerCase(Locale.ROOT).equals(normalizedBucket)
                                                && parts[1].trim().toLowerCase(Locale.ROOT).equals(normalizedRegion));

        if (!allowed) {
            throw S3DownloadValidationException.bucketNotAllowed(bucket, region);
        }
    }

    private void validateFileExtension(String filePath) {
        List<String> allowedExtensions = proxyProperties.getDownloads().getAllowedExtensions();
        if (allowedExtensions == null || allowedExtensions.isEmpty()) {
            log.warn("download extension allowlist is not configured; skipping extension validation");
            return;
        }

        String extension = extractExtension(filePath);
        if (extension == null) {
            throw S3DownloadValidationException.unsupportedFileType("(none)");
        }

        String lowerExtension = extension.toLowerCase(Locale.ROOT);
        boolean supported =
                allowedExtensions.stream()
                        .filter(StringUtils::hasText)
                        .map(ext -> ext.toLowerCase(Locale.ROOT))
                        .anyMatch(lowerExtension::equals);

        if (!supported) {
            throw S3DownloadValidationException.unsupportedFileType(extension);
        }
    }

    private static String extractExtension(String filePath) {
        int lastSlash = filePath.lastIndexOf('/');
        String fileName = lastSlash >= 0 ? filePath.substring(lastSlash + 1) : filePath;
        int lastDot = fileName.lastIndexOf('.');
        if (lastDot <= 0 || lastDot == fileName.length() - 1) {
            return null;
        }
        return fileName.substring(lastDot);
    }

    private URI parsePresignedUrl(String presignedUrl) {
        try {
            URI uri = URI.create(presignedUrl.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || !StringUtils.hasText(uri.getHost())) {
                throw S3DownloadException.presignFailed("Cloud returned an invalid presigned URL");
            }
            return uri;
        } catch (IllegalArgumentException ex) {
            throw S3DownloadException.presignFailed("Cloud returned an invalid presigned URL");
        }
    }

    private void validatePresignedUrlDomain(URI uri) {
        List<String> allowedDomains = proxyProperties.getDownloads().getAllowedDomains();
        if (allowedDomains == null || allowedDomains.isEmpty()) {
            log.warn("download domain allowlist is not configured; skipping domain validation for host={}", uri.getHost());
            return;
        }

        String host = uri.getHost().toLowerCase(Locale.ROOT);
        boolean domainAllowed =
                allowedDomains.stream()
                        .filter(StringUtils::hasText)
                        .map(domain -> domain.toLowerCase(Locale.ROOT))
                        .anyMatch(domain -> domain.equals(host));

        if (!domainAllowed) {
            throw S3DownloadValidationException.domainNotAllowed();
        }
    }
}
