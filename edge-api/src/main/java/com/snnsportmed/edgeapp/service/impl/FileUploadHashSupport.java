package com.snnsportmed.edgeapp.service.impl;

import org.springframework.util.StringUtils;

/** SHA-256 content_hash comparison for upload receive and complete. */
final class FileUploadHashSupport {

    private FileUploadHashSupport() {}

    /**
     * Strips an optional {@code sha256:} prefix from a stored content hash.
     * <p>
     * 1. Returns empty string when the input is blank.
     * 2. Removes the {@code sha256:} prefix when present and returns the hex digest portion.
     */
    static String extractExpectedHex(String contentHash) {
        if (!StringUtils.hasText(contentHash)) {
            return "";
        }
        String expected = contentHash.trim();
        if (expected.startsWith("sha256:")) {
            int colon = expected.indexOf(':');
            expected = expected.length() > colon + 1 ? expected.substring(colon + 1) : expected;
        }
        return expected;
    }

    /**
     * Compares a stored content hash to a computed SHA-256 hex digest.
     * <p>
     * 1. Treats blank stored hash as a mismatch.
     * 2. Normalizes the expected hex via {@link #extractExpectedHex(String)}.
     * 3. Returns {@code true} when expected hex is missing or differs case-insensitively from actual.
     */
    static boolean contentHashMismatch(String contentHash, String actualHex) {
        if (!StringUtils.hasText(contentHash)) {
            return true;
        }
        String expectedHex = extractExpectedHex(contentHash);
        return !StringUtils.hasText(expectedHex) || !expectedHex.equalsIgnoreCase(actualHex);
    }

    /**
     * Returns whether the upload row has a usable SHA-256 content hash for verification.
     * <p>
     * 1. Requires non-blank stored hash wire value.
     * 2. Requires a non-empty hex digest after {@code sha256:} prefix stripping.
     */
    static boolean contentHashDeclared(String contentHash) {
        return StringUtils.hasText(contentHash) && StringUtils.hasText(extractExpectedHex(contentHash));
    }
}
