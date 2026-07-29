package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.exception.InsufficientStorageException;
import com.snnsportmed.edgeapp.exception.InvalidMetadataException;
import com.snnsportmed.edgeapp.service.DiskSpaceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;

@Service
@Slf4j
public class DiskSpaceServiceImpl implements DiskSpaceService {

    private final EdgeProperties edgeProperties;

    public DiskSpaceServiceImpl(EdgeProperties edgeProperties) {
        this.edgeProperties = edgeProperties;
    }

    /**
     * Ensures enough free disk space exists before accepting an upload.
     * <p>
     * 1. Rejects negative file sizes and invalid safety-buffer config.
     * 2. Creates the upload base directory when missing.
     * 3. Compares usable space to requested file size plus configured safety buffer.
     * 4. Throws {@link InsufficientStorageException} when space is too low or the check fails.
     */
    @Override
    public void validateRequiredDiskSpace(long requestedFileSizeBytes, String uploadIdForLog) {
        if (requestedFileSizeBytes < 0) {
            throw new InvalidMetadataException(FileUploadConstants.messageFileSizeBytesNonNegative());
        }

        EdgeProperties.FileUploadProperties fp = edgeProperties.getFileUploadProperties();
        long safetyBufferBytes = fp.getDiskSafetyBufferBytes();
        if (safetyBufferBytes < 0) {
            throw new BaseException(
                    FileUploadConstants.MSG_UPLOAD_DISK_CONFIG_INVALID,
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "UPLOAD_DISK_CONFIG_INVALID");
        }

        try {
            Path basePath =
                    Path.of(edgeProperties.getApp().getUploadsPath()).toAbsolutePath().normalize();

            if (!Files.exists(basePath)) {
                Files.createDirectories(basePath);
            } else if (!Files.isDirectory(basePath)) {
                throw new BaseException(
                        FileUploadConstants.MSG_UPLOAD_BASE_PATH_NOT_DIRECTORY + basePath,
                        HttpStatus.CONFLICT,
                        "UPLOAD_BASE_PATH_INVALID");
            }

            log.debug(
                    "{} upload_id={} phase={} step=disk_precheck base_path={}",
                    FileUploadConstants.LOG_INITIATE_UPLOAD,
                    uploadIdForLog == null ? "-" : uploadIdForLog,
                    FileUploadConstants.PHASE_INITIATE,
                    basePath);

            FileStore fileStore = Files.getFileStore(basePath);
            long usableSpaceBytes = fileStore.getUsableSpace();
            long requiredSpaceBytes = Math.addExact(requestedFileSizeBytes, safetyBufferBytes);

            if (usableSpaceBytes < requiredSpaceBytes) {
                log.error(
                        "{} upload_id={} phase={} step=disk_space_insufficient base_path={} usable_space_bytes={}"
                                + " required_space_bytes={} requested_file_size_bytes={} safety_buffer_bytes={}",
                        FileUploadConstants.LOG_INITIATE_UPLOAD,
                        uploadIdForLog == null ? "-" : uploadIdForLog,
                        FileUploadConstants.PHASE_INITIATE,
                        basePath,
                        usableSpaceBytes,
                        requiredSpaceBytes,
                        requestedFileSizeBytes,
                        safetyBufferBytes);

                throw new InsufficientStorageException(
                        "Not enough local disk space available to perform this operation. ");
            }

            log.debug(
                    "{} upload_id={} phase={} step=disk_precheck_ok base_path={} usable_space_bytes={}"
                            + " required_space_bytes={}",
                    FileUploadConstants.LOG_INITIATE_UPLOAD,
                    uploadIdForLog == null ? "-" : uploadIdForLog,
                    FileUploadConstants.PHASE_INITIATE,
                    basePath,
                    usableSpaceBytes,
                    requiredSpaceBytes);
        } catch (ArithmeticException | IOException ex) {
            throw new InsufficientStorageException("Unable to verify local disk space for upload initiation.", ex);
        }
    }
}
