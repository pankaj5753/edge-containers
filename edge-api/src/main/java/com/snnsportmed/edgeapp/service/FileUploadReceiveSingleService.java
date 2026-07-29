package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.dto.response.FileUploadSinglePutResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.lang.NonNull;

/** Ingests raw file bytes for {@link com.snnsportmed.edgeapp.enums.FileUploadStrategy#SINGLE} uploads. */
public interface FileUploadReceiveSingleService {

    /**
     * Stores the full file body for a single-strategy upload.
     * <p>
     * 1. Serializes concurrent PUTs per {@code upload_id} (409 when another receive is in flight).
     * 2. Loads the row, checks single strategy and status ({@code initiated} only).
     * 3. Streams the body to disk, verifies size and SHA-256 against initiate metadata.
     * 4. Sets status to {@code transfer_pending} or {@code local_only} when stored and writes success audit.
     * 5. Returns the final status and file metadata. HTTP 200 is returned even when success audit persistence
     *    fails (a compensating audit is written instead).
     * <p>
     * Terminal business errors ({@code SIZE_MISMATCH}, {@code HASH_MISMATCH}, {@code FILE_NAME_MISMATCH}) set
     * {@code status=failed} after rollback ({@code retry=false}, new {@code upload_id} required).
     * Other validation failures write {@code FILE_UPLOAD_FAILED} audit after rollback; row status stays
     * {@code initiated} so the client may retry while still eligible.
     */
    @NonNull
    FileUploadSinglePutResponse receiveSingleUpload(String uploadId, HttpServletRequest request);
}
