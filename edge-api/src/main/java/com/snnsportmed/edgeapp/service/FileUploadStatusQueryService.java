package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.dto.response.FileUploadStatusResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.lang.NonNull;

public interface FileUploadStatusQueryService {

    /**
     * Returns upload status for client polling.
     * <p>
     * 1. Validates {@code upload_id} and Bearer token.
     * 2. Loads the upload row; 404 when unknown.
     * 3. Maps DB status to the API response (including transfer and cloud-upload states).
     * 4. For chunked {@code receiving}, scans disk for {@code chunk_N} files and adds {@code chunk_list_received}.
     * 5. For chunked {@code received}, reports full chunk counts; client may call {@code /complete}.
     * 6. After {@code CHUNKS_MISSING} on complete, status is {@code receiving} with reconciled {@code chunks_received}.
     * <p>
     * Production log key: {@code upload_status:status_mapped}.
     */
    @NonNull
    FileUploadStatusResponse getStatus(String uploadId, HttpServletRequest request);
}
