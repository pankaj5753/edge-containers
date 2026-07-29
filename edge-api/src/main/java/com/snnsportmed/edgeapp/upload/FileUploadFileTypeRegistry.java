package com.snnsportmed.edgeapp.upload;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.validation.FileMetadataValidator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Env-bound {@code file_type} wire tokens and per-type extension allowlists. Shared by metadata validation and
 * path template routing so env changes (e.g. adding {@code webm} to video) stay in sync.
 */
@Component
public class FileUploadFileTypeRegistry {

    private final String image;
    private final String video;
    private final String log;
    private final String dicom;
    private final String audio;
    private final String document;
    private final String other;

    private final Map<String, Set<String>> extensionsByFileType;
    private final Set<String> documentPdfsRouteExtensions;
    private final Set<String> documentHtmlRouteExtensions;
    private final Set<String> documentDocumentsRouteExtensions;

    public FileUploadFileTypeRegistry(EdgeProperties edgeProperties) {
        EdgeProperties.FileUploadProperties fp = edgeProperties.getFileUploadProperties();
        this.image = normalizeToken(fp.getFileTypeImage(), "FILE_UPLOAD_FILE_TYPE_IMAGE");
        this.video = normalizeToken(fp.getFileTypeVideo(), "FILE_UPLOAD_FILE_TYPE_VIDEO");
        this.log = normalizeToken(fp.getFileTypeLog(), "FILE_UPLOAD_FILE_TYPE_LOG");
        this.dicom = normalizeToken(fp.getFileTypeDicom(), "FILE_UPLOAD_FILE_TYPE_DICOM");
        this.audio = normalizeToken(fp.getFileTypeAudio(), "FILE_UPLOAD_FILE_TYPE_AUDIO");
        this.document = normalizeToken(fp.getFileTypeDocument(), "FILE_UPLOAD_FILE_TYPE_DOCUMENT");
        this.other = normalizeToken(fp.getFileTypeOther(), "FILE_UPLOAD_FILE_TYPE_OTHER");

        Map<String, Set<String>> byType = new LinkedHashMap<>();
        byType.put(image, normalizeExtensions(fp.getImageExtensions(), "FILE_UPLOAD_IMAGE_EXTENSIONS"));
        byType.put(video, normalizeExtensions(fp.getVideoExtensions(), "FILE_UPLOAD_VIDEO_EXTENSIONS"));
        byType.put(log, normalizeExtensions(fp.getLogExtensions(), "FILE_UPLOAD_LOG_EXTENSIONS"));
        byType.put(dicom, normalizeExtensions(fp.getDicomExtensions(), "FILE_UPLOAD_DICOM_EXTENSIONS"));
        byType.put(audio, normalizeExtensions(fp.getAudioExtensions(), "FILE_UPLOAD_AUDIO_EXTENSIONS"));
        byType.put(document, normalizeExtensions(fp.getDocumentExtensions(), "FILE_UPLOAD_DOCUMENT_EXTENSIONS"));
        byType.put(other, normalizeExtensions(fp.getOtherExtensions(), "FILE_UPLOAD_OTHER_EXTENSIONS"));
        this.extensionsByFileType = Map.copyOf(byType);

        this.documentPdfsRouteExtensions =
                normalizeExtensions(fp.getDocumentPathPdfsExtensions(), "FILE_UPLOAD_DOCUMENT_PATH_PDFS_EXTENSIONS");
        this.documentHtmlRouteExtensions =
                normalizeExtensions(fp.getDocumentPathHtmlExtensions(), "FILE_UPLOAD_DOCUMENT_PATH_HTML_EXTENSIONS");
        this.documentDocumentsRouteExtensions =
                normalizeExtensions(
                        fp.getDocumentPathDocumentsExtensions(), "FILE_UPLOAD_DOCUMENT_PATH_DOCUMENTS_EXTENSIONS");
    }

    public String image() {
        return image;
    }

    public String video() {
        return video;
    }

    public String log() {
        return log;
    }

    public String dicom() {
        return dicom;
    }

    public String audio() {
        return audio;
    }

    public String document() {
        return document;
    }

    public String other() {
        return other;
    }

    public Set<String> allNamedTokens() {
        return Set.of(image, video, log, dicom, audio, document, other);
    }

    public Set<String> allowedFileTypesFromEnv(EdgeProperties.FileUploadProperties fp) {
        return normalizeExtensions(fp.getAllowedFileTypes(), "FILE_UPLOAD_ALLOWED_FILE_TYPES");
    }

    public Set<String> extensionsFor(String fileTypeWire) {
        return extensionsByFileType.getOrDefault(fileTypeWire, Set.of());
    }

    public boolean isExtensionDisallowed(String fileTypeWire, String ext) {
        return !FileUploadExtensionSupport.extensionAllowedForType(extensionsFor(fileTypeWire), ext);
    }

    public Set<String> documentPdfsRouteExtensions() {
        return documentPdfsRouteExtensions;
    }

    public Set<String> documentHtmlRouteExtensions() {
        return documentHtmlRouteExtensions;
    }

    public Set<String> documentDocumentsRouteExtensions() {
        return documentDocumentsRouteExtensions;
    }

    public void validateAtStartup(EdgeProperties.FileUploadProperties fp) {
        Set<String> allowlist = allowedFileTypesFromEnv(fp);
        Set<String> named = allNamedTokens();
        for (String token : named) {
            if (!allowlist.contains(token)) {
                throw new IllegalStateException(
                        "FILE_UPLOAD_FILE_TYPE_* token '" + token + "' must appear in FILE_UPLOAD_ALLOWED_FILE_TYPES");
            }
        }
        if (!allowlist.equals(named)) {
            throw new IllegalStateException(
                    "FILE_UPLOAD_ALLOWED_FILE_TYPES must match the seven FILE_UPLOAD_FILE_TYPE_* values exactly");
        }

        Set<String> documentExts = extensionsFor(document);
        assertSubset(documentPdfsRouteExtensions, documentExts, "FILE_UPLOAD_DOCUMENT_PATH_PDFS_EXTENSIONS");
        assertSubset(documentHtmlRouteExtensions, documentExts, "FILE_UPLOAD_DOCUMENT_PATH_HTML_EXTENSIONS");
        assertSubset(documentDocumentsRouteExtensions, documentExts, "FILE_UPLOAD_DOCUMENT_PATH_DOCUMENTS_EXTENSIONS");

        Set<String> routeUnion = new HashSet<>();
        routeUnion.addAll(documentPdfsRouteExtensions);
        routeUnion.addAll(documentHtmlRouteExtensions);
        routeUnion.addAll(documentDocumentsRouteExtensions);
        if (!routeUnion.equals(documentExts)) {
            throw new IllegalStateException(
                    "FILE_UPLOAD_DOCUMENT_PATH_*_EXTENSIONS must partition FILE_UPLOAD_DOCUMENT_EXTENSIONS");
        }
    }

    private static void assertSubset(Set<String> subset, Set<String> superset, String label) {
        for (String ext : subset) {
            if (!superset.contains(ext)) {
                throw new IllegalStateException(label + " must be a subset of FILE_UPLOAD_DOCUMENT_EXTENSIONS");
            }
        }
    }

    private static String normalizeToken(String raw, String label) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalStateException(label + " must be configured");
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    private static Set<String> normalizeExtensions(
            java.util.List<String> raw, String configLabel) {
        return FileMetadataValidator.normalizeExtensions(raw, configLabel);
    }
}
