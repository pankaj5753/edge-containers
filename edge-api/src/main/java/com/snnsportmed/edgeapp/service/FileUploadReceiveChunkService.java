package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.dto.response.FileUploadChunkReceivedResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.lang.NonNull;

public interface FileUploadReceiveChunkService {

    /**
     * Stores one chunk of a chunked upload on the Edge device.
     * <p>
     * 1. Validates upload_id, Bearer token, chunked strategy, eligible status ({@code initiated},
     *    {@code receiving}, or {@code received}), and chunk number range.
     * 2. Rejects with 409 {@code UPLOAD_RECEIVE_IN_PROGRESS} ({@code retry=true}) when {@code POST /complete}
     *    is assembling for this {@code upload_id}.
     * 3. Uses a per-chunk lock so parallel PUTs for different chunk numbers are allowed.
     * 4. Streams the body to a temp file, then moves it to {@code chunk_N} on disk.
     * 5. Updates the received-chunk count and writes audit logs when needed.
     * 6. Returns status from disk reconciliation: {@code receiving} or {@code received}.
     * <p>
     * Terminal validation errors (invalid chunk number, size mismatch) write a {@code FILE_UPLOAD_FAILED} audit
     * but do not change {@code file_uploads.status}; the client may retry while status remains eligible.
     */
    @NonNull
    FileUploadChunkReceivedResponse receiveChunk(String uploadId, int chunkNumber, HttpServletRequest request);
}
