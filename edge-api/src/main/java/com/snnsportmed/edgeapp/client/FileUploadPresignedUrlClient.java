package com.snnsportmed.edgeapp.client;

import com.snnsportmed.edgeapp.exception.CloudTransferException;

/** Outbound client for the S+N Cloud presigned URL API. */
public interface FileUploadPresignedUrlClient {

    PresignedUrlResponse requestPresignedUrl(PresignedUrlRequest request) throws CloudTransferException;

    /** @deprecated use {@link #requestPresignedUrl(PresignedUrlRequest)} */
    default PresignedUrlResponse requestSinglePutPresignedUrl(PresignedUrlRequest request)
            throws CloudTransferException {
        return requestPresignedUrl(request);
    }

    PresignedUrlResponse completeMultipartUpload(PresignedUrlCompleteRequest request)
            throws CloudTransferException;
}
