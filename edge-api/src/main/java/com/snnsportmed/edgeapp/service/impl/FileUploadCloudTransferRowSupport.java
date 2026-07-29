package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.client.PresignedUrlRequest;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.exception.CloudTransferException;
import com.snnsportmed.edgeapp.upload.FileUploadCloudContentTypeSupport;
import com.snnsportmed.edgeapp.upload.FileUploadCloudS3KeyBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Shared row/path/bucket helpers for single-PUT and multipart cloud transfer workers. */
@Component
@RequiredArgsConstructor
public class FileUploadCloudTransferRowSupport {

    private final EdgeProperties edgeProperties;

    public Path resolveLocalFile(FileUpload row) throws CloudTransferException {
        Path base = Path.of(edgeProperties.getApp().getUploadsPath()).toAbsolutePath().normalize();
        Path receiveDir;
        try {
            receiveDir =
                    FileUploadStorageSupport.resolveReceiveDirectory(
                            base, row.getUploadedbydevice(), row.getLocalpath());
        } catch (Exception e) {
            throw CloudTransferException.localFile(e.getMessage());
        }
        String safeName = FileUploadStorageSupport.safeFileNameComponent(row.getFilename());
        Path localFile = receiveDir.resolve(safeName);
        if (!Files.isRegularFile(localFile)) {
            throw CloudTransferException.localFile("missing file at " + localFile);
        }
        return localFile;
    }

    public String resolveLocalDisplayPath(FileUpload row) {
        try {
            Path base = Path.of(edgeProperties.getApp().getUploadsPath()).toAbsolutePath().normalize();
            Path receiveDir =
                    FileUploadStorageSupport.resolveReceiveDirectory(
                            base, row.getUploadedbydevice(), row.getLocalpath());
            String safeName = FileUploadStorageSupport.safeFileNameComponent(row.getFilename());
            return receiveDir.resolve(safeName).toString().replace('\\', '/');
        } catch (Exception e) {
            return "";
        }
    }

    public String resolveBucket(FileUpload row) throws CloudTransferException {
        if (StringUtils.hasText(row.getS3bucket())) {
            return row.getS3bucket().trim();
        }
        EdgeProperties.FileUploadProperties fp = edgeProperties.getFileUploadProperties();
        String fileType = row.getFiletype() == null ? "" : row.getFiletype().trim().toLowerCase();
        if (fp.getFileTypeLog().equalsIgnoreCase(fileType)) {
            if (StringUtils.hasText(fp.getS3BucketCloudLogs())) {
                return fp.getS3BucketCloudLogs().trim();
            }
        } else if (StringUtils.hasText(fp.getS3BucketCloudMedia())) {
            return fp.getS3BucketCloudMedia().trim();
        }
        throw CloudTransferException.configuration("s3 bucket not configured for upload_id=" + row.getUploadid());
    }

    public String resolveS3Region() throws CloudTransferException {
        String region = edgeProperties.getCloud().getS3Region();
        if (!StringUtils.hasText(region)) {
            throw CloudTransferException.configuration("EDGE_CLOUD_S3_REGION is not configured");
        }
        return region.trim();
    }

    public PresignedUrlRequest buildPresignedUrlRequest(FileUpload row, String bucket, String fileKey, long fileSize)
            throws CloudTransferException {
        return new PresignedUrlRequest(
                edgeProperties.getFacilityId(),
                resolveS3Region(),
                bucket,
                fileKey,
                FileUploadCloudContentTypeSupport.resolveContentType(row.getFilename()),
                fileSize);
    }

    public String buildFileKey(FileUpload row) throws CloudTransferException {
        if (!StringUtils.hasText(edgeProperties.getFacilityId())) {
            throw CloudTransferException.configuration("EDGE_FACILITY_ID is not configured");
        }
        return FileUploadCloudS3KeyBuilder.buildFileKey(
                edgeProperties.getFacilityId(),
                row.getUploadid(),
                row.getLocalpath(),
                row.getFilename(),
                row.getUploadedbydevice());
    }

    public static void validateCloudConfiguration(String facilityId, String cloudBaseUrl)
            throws CloudTransferException {
        if (!StringUtils.hasText(facilityId)) {
            throw CloudTransferException.configuration("EDGE_FACILITY_ID is not configured");
        }
        if (!StringUtils.hasText(cloudBaseUrl)) {
            throw CloudTransferException.configuration("EDGE_CLOUD_BASE_URL is not configured");
        }
    }
}
