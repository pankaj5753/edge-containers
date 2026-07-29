package com.snnsportmed.edgeapp.client;

import com.snnsportmed.edgeapp.dto.request.S3DownloadPresignedUrlRequest;
import com.snnsportmed.edgeapp.dto.response.S3DownloadPresignedUrlResponse;

/** Outbound client for S+N Cloud S3 download presigned URL Lambda. */
public interface S3DownloadPresignedUrlClient {

    S3DownloadPresignedUrlResponse requestDownloadPresignedUrl(S3DownloadPresignedUrlRequest request);
}
