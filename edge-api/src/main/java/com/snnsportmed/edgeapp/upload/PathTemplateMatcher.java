package com.snnsportmed.edgeapp.upload;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Structural match of a concrete path against a template with {@code {uploadid}}, {@code {procedureid}}, {@code {key}} wildcards. */
final class PathTemplateMatcher {

    enum PathStructureIssue {
        FORMAT,
        SPECIAL_CHARACTERS,
        INVALID_PLACEHOLDER
    }

    private PathTemplateMatcher() {}

    static boolean matches(String actualPath, String templatePath) {
        List<String> actual = splitPath(actualPath);
        List<String> template = splitPath(templatePath);
        if (actual.size() != template.size()) {
            return false;
        }
        for (int i = 0; i < actual.size(); i++) {
            if (!segmentMatches(actual.get(i), template.get(i))) {
                return false;
            }
        }
        return true;
    }

    static boolean matchesAny(String actualPath, List<String> templates) {
        for (String template : templates) {
            if (matches(actualPath, template)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Validates client {@code target_file_path} structure before slash collapse normalization.
     *
     * @param slashNormalized path after {@link #normalizeSlashes(String)} and trim
     * @return issue code, or {@code null} when valid
     */
    static PathStructureIssue validateClientPathStructure(String slashNormalized) {
        if (slashNormalized == null || slashNormalized.isBlank() || !slashNormalized.startsWith("/")) {
            return PathStructureIssue.FORMAT;
        }
        if (slashNormalized.contains("//")) {
            return PathStructureIssue.FORMAT;
        }
        if (slashNormalized.contains("..") || slashNormalized.indexOf('\0') >= 0) {
            return PathStructureIssue.FORMAT;
        }
        List<String> segments = splitPathStrict(slashNormalized);
        if (segments.isEmpty()) {
            return PathStructureIssue.FORMAT;
        }
        for (String segment : segments) {
            PathStructureIssue segmentIssue = validatePathSegment(segment);
            if (segmentIssue != null) {
                return segmentIssue;
            }
        }
        return null;
    }

    private static PathStructureIssue validatePathSegment(String segment) {
        if (isWhitelistedPlaceholder(segment)) {
            return null;
        }
        if (segment.startsWith("{") && segment.endsWith("}")) {
            return PathStructureIssue.INVALID_PLACEHOLDER;
        }
        if (!containsAlphanumeric(segment)) {
            return PathStructureIssue.SPECIAL_CHARACTERS;
        }
        return null;
    }

    private static boolean isWhitelistedPlaceholder(String segment) {
        String lower = segment.toLowerCase(Locale.ROOT);
        return FileUploadConstants.PATH_PLACEHOLDER_UPLOAD_ID.equals(lower)
                || FileUploadConstants.PATH_PLACEHOLDER_PROCEDURE_ID.equals(lower)
                || FileUploadConstants.PATH_PLACEHOLDER_KEY.equals(lower);
    }

    private static boolean containsAlphanumeric(String segment) {
        for (int i = 0; i < segment.length(); i++) {
            if (Character.isLetterOrDigit(segment.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /** Strict segment split; caller must reject {@code //} before invoking. */
    static List<String> splitPathStrict(String path) {
        String normalized = normalizeSlashes(path);
        if (normalized.isEmpty() || "/".equals(normalized)) {
            return List.of();
        }
        String trimmed = normalized;
        if (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1);
        }
        if (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        if (trimmed.isEmpty()) {
            return List.of();
        }
        String[] parts = trimmed.split("/", -1);
        List<String> out = new ArrayList<>(parts.length);
        for (String part : parts) {
            if (part.isEmpty()) {
                return List.of();
            }
            out.add(part);
        }
        return out;
    }

    private static boolean segmentMatches(String actualSegment, String templateSegment) {
        String t = templateSegment.toLowerCase(Locale.ROOT);
        if (FileUploadConstants.PATH_PLACEHOLDER_UPLOAD_ID.equals(t)
                || FileUploadConstants.PATH_PLACEHOLDER_PROCEDURE_ID.equals(t)
                || FileUploadConstants.PATH_PLACEHOLDER_KEY.equals(t)) {
            return actualSegment != null && !actualSegment.isBlank();
        }
        return actualSegment.equals(templateSegment);
    }

    static List<String> splitPath(String path) {
        String normalized = normalizeSlashes(path);
        if (normalized.isEmpty() || "/".equals(normalized)) {
            return List.of();
        }
        String trimmed = normalized;
        if (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1);
        }
        if (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        if (trimmed.isEmpty()) {
            return List.of();
        }
        String[] parts = trimmed.split("/");
        List<String> out = new ArrayList<>(parts.length);
        for (String part : parts) {
            if (!part.isEmpty()) {
                out.add(part);
            }
        }
        return out;
    }

    static String normalizeSlashes(String path) {
        if (path == null) {
            return "";
        }
        return path.trim().replace('\\', '/');
    }

    /** Leading and trailing {@code /} for relative upload path templates and client paths. */
    static String normalizeRelativePath(String path) {
        if (path == null || path.isBlank()) {
            return path == null ? "" : path.trim();
        }
        String n = normalizeSlashes(path);
        if (!n.startsWith("/")) {
            n = "/" + n;
        }
        if (!n.endsWith("/")) {
            n = n + "/";
        }
        return n;
    }
}
