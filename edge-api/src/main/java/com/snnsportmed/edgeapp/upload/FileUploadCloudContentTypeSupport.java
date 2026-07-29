package com.snnsportmed.edgeapp.upload;

import java.util.Locale;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;

/** Maps upload filenames to Content-Type for presigned single-PUT signing. */
public final class FileUploadCloudContentTypeSupport {

    private static final Map<String, String> EXTENSION_CONTENT_TYPES =
            Map.ofEntries(
                    Map.entry("jpg", MediaType.IMAGE_JPEG_VALUE),
                    Map.entry("jpeg", MediaType.IMAGE_JPEG_VALUE),
                    Map.entry("png", MediaType.IMAGE_PNG_VALUE),
                    Map.entry("gif", "image/gif"),
                    Map.entry("bmp", "image/bmp"),
                    Map.entry("tif", "image/tiff"),
                    Map.entry("tiff", "image/tiff"),
                    Map.entry("svg", "image/svg+xml"),
                    Map.entry("mp4", "video/mp4"),
                    Map.entry("mov", "video/quicktime"),
                    Map.entry("mpeg", "video/mpeg"),
                    Map.entry("avi", "video/x-msvideo"),
                    Map.entry("mp3", "audio/mpeg"),
                    Map.entry("wav", "audio/wav"),
                    Map.entry("txt", MediaType.TEXT_PLAIN_VALUE),
                    Map.entry("json", MediaType.APPLICATION_JSON_VALUE),
                    Map.entry("pdf", MediaType.APPLICATION_PDF_VALUE),
                    Map.entry("html", MediaType.TEXT_HTML_VALUE),
                    Map.entry("zip", "application/zip"),
                    Map.entry("dcm", "application/dicom"));

    private FileUploadCloudContentTypeSupport() {}

    public static String resolveContentType(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }
        String ext = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        return EXTENSION_CONTENT_TYPES.getOrDefault(ext, MediaType.APPLICATION_OCTET_STREAM_VALUE);
    }
}
