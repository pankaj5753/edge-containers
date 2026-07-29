package com.snnsportmed.edgeapp.service;

public interface DiskSpaceService {

    /**
     * Ensures enough free disk space exists before accepting an upload.
     * <p>
     * 1. Validates requested size and configured safety buffer.
     * 2. Checks usable space on the filesystem hosting the upload base directory.
     * 3. Throws when space is insufficient or the check cannot complete.
     *
     * @param uploadIdForLog optional {@code upload_id} for structured logs; use {@code null} when not yet assigned
     */
    void validateRequiredDiskSpace(long requestedFileSizeBytes, String uploadIdForLog);
}
