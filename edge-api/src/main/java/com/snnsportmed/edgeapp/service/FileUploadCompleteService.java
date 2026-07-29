package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.dto.response.FileUploadCompleteResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.lang.NonNull;

public interface FileUploadCompleteService {

    /**
     * Assembles a chunked upload into the final file on disk.
     * <p>
     * 1. Validates {@code upload_id} and Bearer token; serializes concurrent complete calls per upload (409).
     * 2. Returns idempotent HTTP 200 when status is already {@code transfer_pending} or {@code local_only}.
     * 3. Rejects with 409 {@code COMPLETE_REQUIRES_RECEIVED} when status is {@code initiated}.
     * 4. When status is {@code receiving} or {@code received}, verifies chunk files on disk; on gaps downgrades to
     *    {@code receiving} and throws {@code CHUNKS_MISSING} (409 when prior status was {@code receiving}, 400 when
     *    prior status was {@code received}). When {@code receiving} and all chunks are on disk, assembles anyway.
     * 5. Concatenates chunks, checks size and SHA-256 when declared, promotes to stored status, and writes audit.
     * 6. Terminal business errors (size/hash/name/invalid metadata) set {@code failed} after rollback with {@code retry=false}.
     * 7. Deletes chunk files after DB commit (Phase B).
     */
    @NonNull
    FileUploadCompleteResponse completeUpload(String uploadId, HttpServletRequest request);
}
