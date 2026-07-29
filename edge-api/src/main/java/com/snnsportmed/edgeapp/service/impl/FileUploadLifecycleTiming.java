package com.snnsportmed.edgeapp.service.impl;

/** Optional timing fields for {@code | timing ...} log suffixes; {@code -1} means omit from output. */
public final class FileUploadLifecycleTiming {

    long scanMs = -1L;
    long streamMs = -1L;
    long uploadProgressMs = -1L;
    long auditMs = -1L;
    long totalMs = -1L;

    public FileUploadLifecycleTiming scanMs(long value) {
        this.scanMs = value;
        return this;
    }

    public FileUploadLifecycleTiming streamMs(long value) {
        this.streamMs = value;
        return this;
    }

    public FileUploadLifecycleTiming uploadProgressMs(long value) {
        this.uploadProgressMs = value;
        return this;
    }

    public FileUploadLifecycleTiming auditMs(long value) {
        this.auditMs = value;
        return this;
    }

    public FileUploadLifecycleTiming totalMs(long value) {
        this.totalMs = value;
        return this;
    }

    public String formatBlock() {
        StringBuilder sb = new StringBuilder(" | timing");
        appendIfPresent(sb, "scan_ms", scanMs);
        appendIfPresent(sb, "stream_ms", streamMs);
        appendIfPresent(sb, "upload_progress_ms", uploadProgressMs);
        appendIfPresent(sb, "audit_ms", auditMs);
        appendIfPresent(sb, "total_ms", totalMs);
        return sb.toString();
    }

    private static void appendIfPresent(StringBuilder sb, String key, long value) {
        if (value >= 0L) {
            sb.append(' ').append(key).append('=').append(value);
        }
    }
}
