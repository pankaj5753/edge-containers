package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.dto.request.FileUploadInitiateRequest;
import com.snnsportmed.edgeapp.dto.response.FileUploadInitiateResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface FileUploadInitiateService {

    /**
     * Starts an upload on the Edge device.
     * <p>
     * 1. Validates metadata, Bearer header, content hash, and {@code target_file_path} (shared procedure/log
     *    prefix gates; CCU DICOM under {@code /procedures/{uploadid}/dicom/}; tablet rejects DICOM metadata only).
     * 2. Picks single vs chunked strategy from file size and checks disk space.
     * 3. Creates the {@code file_uploads} row and writes an upload-initiated audit entry.
     * 4. Returns {@code upload_id} and strategy so the client can send bytes next.
     * <p>
     * Note: upload row and audit persist in one transaction — either both commit or both roll back.
     */
    FileUploadInitiateResponse initiateUpload(FileUploadInitiateRequest request, HttpServletRequest httpRequest);
}
