package com.snnsportmed.edgeapp.service;

/** Scheduled cloud transfer worker (single PUT ≤ threshold). */
public interface FileUploadCloudTransferService {

    void runTransferPass();
}
