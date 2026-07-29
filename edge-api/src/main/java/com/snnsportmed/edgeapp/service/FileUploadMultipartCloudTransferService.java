package com.snnsportmed.edgeapp.service;

/** Scheduled cloud transfer worker for multipart uploads ({@code file_size_bytes > singleThresholdBytes}). */
public interface FileUploadMultipartCloudTransferService {

    void runTransferPass();
}
