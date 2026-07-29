package com.snnsportmed.edgeapp.upload;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Collects per-upload purge conditions for one console summary at end of run (avoids per-path WARN spam).
 * Not persisted to audit DB.
 */
public final class FileUploadPurgeRunIssues {

    private static final int MAX_REASON_CHARS = 120;

    private final Set<String> missingDirectory = new LinkedHashSet<>();
    private final Set<String> filesAlreadyMissing = new LinkedHashSet<>();
    private final Set<String> skipNoLocalPath = new LinkedHashSet<>();
    private final Map<String, String> skipInvalidPath = new LinkedHashMap<>();
    private final Set<String> directoryNotEmpty = new LinkedHashSet<>();
    private final Map<String, String> sizeFailed = new LinkedHashMap<>();
    private final Map<String, String> deleteFailed = new LinkedHashMap<>();
    private final Map<String, String> listChunksFailed = new LinkedHashMap<>();

    public void recordMissingDirectory(String uploadId) {
        missingDirectory.add(uploadId);
    }

    public void recordFileAlreadyMissing(String uploadId) {
        filesAlreadyMissing.add(uploadId);
    }

    public void recordSkipNoLocalPath(String uploadId) {
        skipNoLocalPath.add(uploadId);
    }

    public void recordSkipInvalidPath(String uploadId, String reason) {
        skipInvalidPath.putIfAbsent(uploadId, sanitizeReason(reason));
    }

    public void recordDirectoryNotEmpty(String uploadId) {
        directoryNotEmpty.add(uploadId);
    }

    public void recordSizeFailed(String uploadId, String reason) {
        sizeFailed.putIfAbsent(uploadId, sanitizeReason(reason));
    }

    public void recordSizeFailed(String uploadId, IOException cause) {
        sizeFailed.putIfAbsent(uploadId, formatIoFailureReason(cause));
    }

    public void recordDeleteFailed(String uploadId, String reason) {
        deleteFailed.putIfAbsent(uploadId, sanitizeReason(reason));
    }

    public void recordDeleteFailed(String uploadId, IOException cause) {
        deleteFailed.putIfAbsent(uploadId, formatIoFailureReason(cause));
    }

    public void recordListChunksFailed(String uploadId, String reason) {
        listChunksFailed.putIfAbsent(uploadId, sanitizeReason(reason));
    }

    public void recordListChunksFailed(String uploadId, IOException cause) {
        listChunksFailed.putIfAbsent(uploadId, formatIoFailureReason(cause));
    }

    public boolean hasAny() {
        return !missingDirectory.isEmpty()
                || !filesAlreadyMissing.isEmpty()
                || !skipNoLocalPath.isEmpty()
                || !skipInvalidPath.isEmpty()
                || !directoryNotEmpty.isEmpty()
                || !sizeFailed.isEmpty()
                || !deleteFailed.isEmpty()
                || !listChunksFailed.isEmpty();
    }

    public static String formatUploadIds(Set<String> uploadIds) {
        if (uploadIds.isEmpty()) {
            return "none";
        }
        return uploadIds.stream().collect(Collectors.joining(",", "[", "]"));
    }

    /** e.g. {@code [id1(permission denied),id2(file locked)]} */
    public static String formatUploadIdsWithReasons(Map<String, String> uploadIdToReason) {
        if (uploadIdToReason.isEmpty()) {
            return "none";
        }
        return uploadIdToReason.entrySet().stream()
                .map(e -> e.getKey() + "(" + e.getValue() + ")")
                .collect(Collectors.joining(",", "[", "]"));
    }

    /**
     * Prefer exception type and filesystem reason over full paths (long {@code getMessage()} values
     * truncate away the useful tail in aggregated purge logs).
     */
    public static String formatIoFailureReason(IOException cause) {
        if (cause == null) {
            return "unknown";
        }
        if (cause instanceof FileSystemException fse) {
            String reason = fse.getReason();
            if (reason != null && !reason.isBlank()) {
                return sanitizeReason(fse.getClass().getSimpleName() + ": " + reason);
            }
        }
        String message = cause.getMessage();
        if (message == null || message.isBlank()) {
            return cause.getClass().getSimpleName();
        }
        String oneLine = message.replace('\n', ' ').replace('\r', ' ').trim();
        int colon = oneLine.lastIndexOf(':');
        if (colon >= 0 && colon < oneLine.length() - 1) {
            String tail = oneLine.substring(colon + 1).trim();
            if (!tail.isEmpty() && tail.length() < oneLine.length()) {
                return sanitizeReason(cause.getClass().getSimpleName() + ": " + tail);
            }
        }
        if (looksLikeAbsolutePath(oneLine)) {
            return sanitizeReason(cause.getClass().getSimpleName());
        }
        return sanitizeReason(cause.getClass().getSimpleName() + ": " + oneLine);
    }

    private static boolean looksLikeAbsolutePath(String value) {
        return value.startsWith("/") || value.matches("^[A-Za-z]:\\\\.*");
    }

    private static String sanitizeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return "unknown";
        }
        String oneLine = reason.replace('\n', ' ').replace('\r', ' ').trim();
        if (oneLine.length() <= MAX_REASON_CHARS) {
            return oneLine;
        }
        return oneLine.substring(0, MAX_REASON_CHARS) + "...";
    }

    public Set<String> missingDirectory() {
        return Set.copyOf(missingDirectory);
    }

    public Set<String> filesAlreadyMissing() {
        return Set.copyOf(filesAlreadyMissing);
    }

    public Set<String> skipNoLocalPath() {
        return Set.copyOf(skipNoLocalPath);
    }

    public Map<String, String> skipInvalidPath() {
        return Map.copyOf(skipInvalidPath);
    }

    public Set<String> directoryNotEmpty() {
        return Set.copyOf(directoryNotEmpty);
    }

    public Map<String, String> sizeFailed() {
        return Map.copyOf(sizeFailed);
    }

    public Map<String, String> deleteFailed() {
        return Map.copyOf(deleteFailed);
    }

    public Map<String, String> listChunksFailed() {
        return Map.copyOf(listChunksFailed);
    }
}
