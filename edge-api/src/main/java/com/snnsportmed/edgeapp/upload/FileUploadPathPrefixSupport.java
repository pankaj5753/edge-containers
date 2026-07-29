package com.snnsportmed.edgeapp.upload;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.validation.FileMetadataValidator;
import java.util.Locale;
import java.util.Set;

/** Prefix matching and env-backed {@code initiated_by} helpers for upload path validation and routing. */
final class FileUploadPathPrefixSupport {

    private FileUploadPathPrefixSupport() {}

    static boolean startsWithPrefix(String normalizedPath, String prefixTemplate) {
        if (normalizedPath == null || prefixTemplate == null) {
            return false;
        }
        String path = PathTemplateMatcher.normalizeRelativePath(normalizedPath).toLowerCase(Locale.ROOT);
        String prefix = PathTemplateMatcher.normalizeRelativePath(prefixTemplate).toLowerCase(Locale.ROOT);
        return path.startsWith(prefix);
    }

    /** Legacy root {@code /procedures/dicom/{uploadid}/} — not supported after unified path routing. */
    static boolean isLegacyDicomRootPath(String normalizedPath) {
        if (normalizedPath == null) {
            return false;
        }
        String path = PathTemplateMatcher.normalizeRelativePath(normalizedPath).toLowerCase(Locale.ROOT);
        return path.startsWith("/procedures/dicom/");
    }

    /** DICOM path segment under the shared procedure base: {@code /procedures/{uploadid}/dicom/}. */
    static String dicomSegmentPrefix(String basePathProcedures) {
        String base = PathTemplateMatcher.normalizeRelativePath(basePathProcedures).toLowerCase(Locale.ROOT);
        return base + "dicom/";
    }

    static Set<String> allowedInitiatedBySet(EdgeProperties.FileUploadProperties fp) {
        return FileMetadataValidator.normalizeExtensions(
                fp.getAllowedInitiatedBy(), "FILE_UPLOAD_ALLOWED_INITIATED_BY");
    }

    static String normalizeDevice(String initiatedBy) {
        return initiatedBy == null ? "" : initiatedBy.trim().toLowerCase(Locale.ROOT);
    }
}
