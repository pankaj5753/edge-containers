package com.snnsportmed.edgeapp.upload;

import java.util.Locale;
import org.springframework.util.StringUtils;

/** Builds S3 {@code file_key} values for presigned URL requests. */
public final class FileUploadCloudS3KeyBuilder {

    static final String LOGS_PREFIX = "logs/";

    private FileUploadCloudS3KeyBuilder() {}

    /**
     * Media: {@code {relative-local-path}/{safeFileName}} (no facility prefix; facility is a separate
     * request field). Tablet/CCU logs (service or audit): {@code {facilityId}/logs/{device}/{safeFileName}}.
     */
    public static String buildFileKey(
            String facilityId,
            String uploadId,
            String localPath,
            String fileName,
            String uploadedByDevice) {
        if (!StringUtils.hasText(uploadId)) {
            throw new IllegalArgumentException("uploadId is required");
        }
        if (!StringUtils.hasText(localPath)) {
            throw new IllegalArgumentException("localPath is required");
        }
        String safeName = safeFileNameComponent(fileName);
        if (isLogLocalPath(localPath)) {
            if (!StringUtils.hasText(facilityId)) {
                throw new IllegalArgumentException("facilityId is required for log uploads");
            }
            String device = resolveLogDeviceSubfolder(uploadedByDevice);
            return joinSegments(facilityId.trim(), LOGS_PREFIX + device, safeName);
        }
        String relative = stripUploadIdFromLocalPath(localPath.trim().replace('\\', '/'), uploadId);
        return joinSegments(relative, safeName);
    }

    static boolean isLogLocalPath(String localPath) {
        String normalized = normalizePath(localPath);
        return normalized.startsWith("logs/service/") || normalized.startsWith("logs/audit/");
    }

    static String resolveLogDeviceSubfolder(String uploadedByDevice) {
        String device = uploadedByDevice == null ? "" : uploadedByDevice.trim().toLowerCase(Locale.ROOT);
        if (!StringUtils.hasText(device)) {
            throw new IllegalArgumentException("uploadedByDevice is required for log uploads");
        }
        return device;
    }

    static String normalizePath(String localPath) {
        String path = localPath.trim().replace('\\', '/').toLowerCase(Locale.ROOT);
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        return path;
    }

    static String safeFileNameComponent(String name) {
        if (!StringUtils.hasText(name)) {
            return "upload.dat";
        }
        String n = name.replace('\\', '/');
        int i = n.lastIndexOf('/');
        n = i >= 0 ? n.substring(i + 1) : n;
        n = n.trim();
        if (n.isEmpty() || "..".equals(n) || n.contains("..")) {
            return "upload.dat";
        }
        return n;
    }

    static String stripUploadIdFromLocalPath(String normalizedPath, String uploadId) {
        String path = normalizedPath;
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        String[] prefixes =
                new String[] {
                    "procedures/" + uploadId + "/",
                    "procedures/dicom/" + uploadId + "/",
                    "logs/service/" + uploadId + "/",
                    "logs/audit/" + uploadId + "/"
                };
        for (String prefix : prefixes) {
            if (path.regionMatches(true, 0, prefix, 0, prefix.length())) {
                path = path.substring(prefix.length());
                break;
            }
        }
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        if (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    static String joinSegments(String... segments) {
        StringBuilder out = new StringBuilder();
        for (String segment : segments) {
            if (!StringUtils.hasText(segment)) {
                continue;
            }
            String part = segment.trim();
            while (part.startsWith("/")) {
                part = part.substring(1);
            }
            while (part.endsWith("/")) {
                part = part.substring(0, part.length() - 1);
            }
            if (part.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append('/');
            }
            out.append(part);
        }
        return out.toString();
    }
}
