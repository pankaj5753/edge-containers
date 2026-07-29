package com.snnsportmed.edgeapp.constants;

/** Path segments for S+N Cloud API Gateway routes (append to {@code EDGE_CLOUD_BASE_URL}). */
public final class EdgeCloudApiPaths {

    public static final String UPLOAD_PRESIGNED_URL = "/v1/upload/presigned-url";
    public static final String DOWNLOAD_PRESIGNED_URL = "/v1/download/presigned-url";

    private EdgeCloudApiPaths() {}
}
