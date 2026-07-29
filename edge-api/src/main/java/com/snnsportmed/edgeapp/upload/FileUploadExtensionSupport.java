package com.snnsportmed.edgeapp.upload;

import java.util.Locale;
import java.util.Set;

/** Shared extension extraction and zip routing used by metadata validation and path templates. */
public final class FileUploadExtensionSupport {

    private FileUploadExtensionSupport() {}

    public static String extractExtension(String filename) {
        if (filename == null || filename.isEmpty()) {
            return "";
        }
        String n = filename.trim().replace('\\', '/');
        int slash = n.lastIndexOf('/');
        if (slash >= 0) {
            n = n.substring(slash + 1);
        }
        int dot = n.lastIndexOf('.');
        if (dot < 0 || dot == n.length() - 1) {
            return "";
        }
        return n.substring(dot + 1).trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isZip(String ext) {
        return "zip".equals(ext);
    }

    public static boolean extensionAllowedForType(Set<String> allowed, String ext) {
        return allowed != null && allowed.contains(ext);
    }
}
