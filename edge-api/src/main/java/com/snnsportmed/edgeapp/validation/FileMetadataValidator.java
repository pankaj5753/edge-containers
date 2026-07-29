package com.snnsportmed.edgeapp.validation;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.exception.InvalidMetadataException;
import com.snnsportmed.edgeapp.upload.FileUploadExtensionSupport;
import com.snnsportmed.edgeapp.upload.FileUploadFileTypeRegistry;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Validates upload metadata using per-type extension allowlists from {@link EdgeProperties#getFileUploadProperties()}
 * (bound from env vars such as {@code FILE_UPLOAD_IMAGE_EXTENSIONS}).
 */
@Component
public class FileMetadataValidator {

    private final FileUploadFileTypeRegistry fileTypeRegistry;
    private final EdgeProperties edgeProperties;

    public FileMetadataValidator(FileUploadFileTypeRegistry fileTypeRegistry, EdgeProperties edgeProperties) {
        this.fileTypeRegistry = fileTypeRegistry;
        this.edgeProperties = edgeProperties;
    }

    public static Set<String> normalizeExtensions(List<String> raw, String configLabel) {
        if (raw == null || raw.isEmpty()) {
            throw new IllegalStateException(
                    "Upload extension list is empty for " + configLabel + "; configure env or edge.fileuploadproperties");
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String entry : raw) {
            if (entry == null) {
                continue;
            }
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.contains(",")) {
                Arrays.stream(trimmed.split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .map(s -> s.toLowerCase(Locale.ROOT))
                        .forEach(out::add);
            } else {
                out.add(trimmed.toLowerCase(Locale.ROOT));
            }
        }
        if (out.isEmpty()) {
            throw new IllegalStateException(
                    "Upload extension list resolved to no tokens for " + configLabel + " (check comma-separated values)");
        }
        return Set.copyOf(out);
    }

    /**
     * Validates {@code initiated_by} against env-configured allowed device origins.
     * <p>
     * 1. Normalizes the wire value to lowercase.
     * 2. Rejects when the value is not in {@code FILE_UPLOAD_ALLOWED_INITIATED_BY} (tablet or ccu).
     */
    public void validateInitiatedBy(String trimmedInitiatedBy) {
        String key = trimmedInitiatedBy == null ? "" : trimmedInitiatedBy.trim().toLowerCase(Locale.ROOT);
        EdgeProperties.FileUploadProperties fp = edgeProperties.getFileUploadProperties();
        if (!normalizeExtensions(fp.getAllowedInitiatedBy(), "FILE_UPLOAD_ALLOWED_INITIATED_BY")
                .contains(key)) {
            throw new InvalidMetadataException(FileUploadConstants.messageInitiatedByMustBeTabletOrCcu());
        }
    }

    /**
     * Validates file type and filename against configured extension allowlists and safe filename shape.
     * <p>
     * 1. Rejects path separators, traversal segments, and overlong filenames.
     * 2. Ensures {@code file_type} is in the configured allowlist.
     * 3. Requires a non-empty extension allowed for the declared {@code file_type}.
     */
    public void validate(String normalizedFileType, String filename) {
        validateSafeFileNameShape(filename);

        if (filename != null && filename.length() > FileUploadConstants.MAX_FILE_NAME_LENGTH) {
            throw new InvalidMetadataException(FileUploadConstants.messageFileNameExceedsMaxLength());
        }

        String fileType = resolveFileType(normalizedFileType);
        String ext = FileUploadExtensionSupport.extractExtension(filename);
        if (ext.isEmpty()) {
            throw new InvalidMetadataException(FileUploadConstants.messageFileNameMissingExtension());
        }
        if (fileTypeRegistry.isExtensionDisallowed(fileType, ext)) {
            throw new InvalidMetadataException(
                    FileUploadConstants.messageExtensionNotValidForFileType(fileType));
        }
    }

    static void validateSafeFileNameShape(String filename) {
        if (!StringUtils.hasText(filename)) {
            throw new InvalidMetadataException(FileUploadConstants.messageUnsafeFileName());
        }
        String trimmed = filename.trim();
        if (trimmed.isEmpty()) {
            throw new InvalidMetadataException(FileUploadConstants.messageUnsafeFileName());
        }
        if (trimmed.indexOf('/') >= 0
                || trimmed.indexOf('\\') >= 0
                || trimmed.contains("..")
                || trimmed.indexOf('\0') >= 0) {
            throw new InvalidMetadataException(FileUploadConstants.messageUnsafeFileName());
        }
        String lastSegment = trimmed.replace('\\', '/');
        int slash = lastSegment.lastIndexOf('/');
        if (slash >= 0) {
            lastSegment = lastSegment.substring(slash + 1).trim();
        }
        if (lastSegment.isEmpty() || "..".equals(lastSegment) || lastSegment.contains("..")) {
            throw new InvalidMetadataException(FileUploadConstants.messageUnsafeFileName());
        }
    }

    String resolveFileType(String normalizedFileType) {
        Set<String> allowed =
                fileTypeRegistry.allowedFileTypesFromEnv(edgeProperties.getFileUploadProperties());
        if (!allowed.contains(normalizedFileType)) {
            throw new InvalidMetadataException(FileUploadConstants.messageAllowedFileTypes(allowed));
        }
        return normalizedFileType;
    }
}
