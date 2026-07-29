package com.snnsportmed.edgeapp.client;

import com.snnsportmed.edgeapp.exception.CloudTransferException;
import java.nio.file.Path;

/** Direct HTTP PUT to S3 using a presigned URL (no AWS SDK on edge). */
public interface FileUploadS3PutClient {

    /**
     * Uploads {@code localFile} via presigned PUT. Returns S3 ETag (quotes stripped) on HTTP 200.
     */
    String putObject(String presignedUrl, Path localFile, String contentType, long contentLengthBytes)
            throws CloudTransferException;

    /**
     * Uploads a byte range of {@code localFile} via presigned multipart part PUT.
     * Returns S3 ETag (quotes stripped) on HTTP 200.
     */
    String putPart(
            String presignedUrl,
            Path localFile,
            long offset,
            long partLength,
            String contentType,
            int partNumber)
            throws CloudTransferException;
}
