package com.snnsportmed.edgeapp.upload;

/** Per-upload disk purge outcome (one receive directory). */
public record FileUploadPurgeDirectoryResult(
        int filesDeleted, int chunksDeleted, long bytesReclaimed, int errors, boolean noDeletesNeeded) {

    public static FileUploadPurgeDirectoryResult empty() {
        return new FileUploadPurgeDirectoryResult(0, 0, 0L, 0, false);
    }

    /** Receive directory absent or already removed — no file deletes attempted. */
    public static FileUploadPurgeDirectoryResult receiveDirectoryAbsent() {
        return new FileUploadPurgeDirectoryResult(0, 0, 0L, 0, true);
    }

    public FileUploadPurgeDirectoryResult add(FileUploadPurgeDirectoryResult other) {
        return new FileUploadPurgeDirectoryResult(
                filesDeleted + other.filesDeleted,
                chunksDeleted + other.chunksDeleted,
                bytesReclaimed + other.bytesReclaimed,
                errors + other.errors,
                noDeletesNeeded || other.noDeletesNeeded);
    }
}
